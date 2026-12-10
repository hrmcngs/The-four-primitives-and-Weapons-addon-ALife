package com.example.mawalife.entity.ai;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.ToDoubleFunction;
import java.util.regex.Pattern;

/** Compiles the numeric and control-flow subset used by the bundled Common Lisp files. */
final class LispProgram {
    private static final int MAX_VALUES = 6;
    private static final Pattern TOKEN = Pattern.compile(";[^\\r\\n]*|[^\\s();]+|[()]");

    private final int arity;
    private final int slots;
    private final Body body;

    private LispProgram(int arity, int slots, Body body) {
        this.arity = arity;
        this.slots = slots;
        this.body = body;
    }

    static double truth(boolean value) {
        return value ? 1.0 : Double.NaN;
    }

    static boolean isTrue(double value) {
        return !Double.isNaN(value);
    }

    void run(Frame frame, double... arguments) {
        if (arguments.length != arity) {
            throw new IllegalArgumentException("Expected " + arity + " Lisp arguments");
        }
        if (frame.locals.length < slots) {
            frame.locals = new double[slots];
        }
        System.arraycopy(arguments, 0, frame.locals, 0, arity);
        body.run(frame);
    }

    static Map<String, LispProgram> compile(String source, ToDoubleFunction<String> keyword) {
        Reader reader = new Reader(source);
        Map<String, Definition> definitions = new HashMap<>();
        while (reader.hasNext()) {
            Form declaration = reader.read();
            if (declaration.forms().size() != 4 || !declaration.at(0).named("defun")) {
                throw new IllegalArgumentException("Expected (defun name (parameters) expression)");
            }
            String name = declaration.at(1).symbol();
            List<String> parameters = declaration.at(2).forms().stream().map(Form::symbol).toList();
            if (definitions.putIfAbsent(name, new Definition(parameters, declaration.at(3))) != null) {
                throw new IllegalArgumentException("Duplicate Lisp function " + name);
            }
        }
        Map<String, LispProgram> programs = new HashMap<>();
        definitions.forEach((name, definition) -> {
            Compiler compiler = new Compiler(definitions, keyword);
            Map<String, Integer> scope = new HashMap<>();
            for (String parameter : definition.parameters()) {
                scope.put(parameter, compiler.slots++);
            }
            Body body = compiler.body(definition.body(), scope);
            programs.put(name, new LispProgram(definition.parameters().size(), compiler.slots, body));
        });
        return Map.copyOf(programs);
    }

    static final class Frame {
        private double[] locals = new double[16];
        private final double[] values = new double[MAX_VALUES];

        double get(int index) {
            return values[index];
        }
    }

    @FunctionalInterface
    private interface Body {
        void run(Frame frame);
    }

    @FunctionalInterface
    private interface Expression {
        double eval(Frame frame);
    }

    private record Definition(List<String> parameters, Form body) {}

    private record Form(String atom, List<Form> children) {
        String symbol() {
            if (atom == null) throw new IllegalArgumentException("Expected a Lisp symbol");
            return atom;
        }

        List<Form> forms() {
            if (children == null) throw new IllegalArgumentException("Expected a Lisp list");
            return children;
        }

        Form at(int index) {
            return forms().get(index);
        }

        boolean named(String name) {
            return name.equals(atom);
        }

        boolean startsWith(String name) {
            return children != null && !children.isEmpty() && at(0).named(name);
        }
    }

    private static final class Reader {
        private final List<String> tokens;
        private int position;

        Reader(String source) {
            tokens = TOKEN.matcher(source).results().map(match -> match.group())
                    .filter(token -> !token.startsWith(";")).toList();
        }

        boolean hasNext() {
            return position < tokens.size();
        }

        Form read() {
            if (!hasNext()) throw new IllegalArgumentException("Unexpected end of Lisp file");
            String token = tokens.get(position++);
            if (")".equals(token)) throw new IllegalArgumentException("Unexpected closing parenthesis");
            if (!"(".equals(token)) return new Form(token, null);

            List<Form> forms = new ArrayList<>();
            while (hasNext() && !")".equals(tokens.get(position))) {
                forms.add(read());
            }
            if (!hasNext()) throw new IllegalArgumentException("Unclosed Lisp form");
            position++;
            return new Form(null, forms);
        }
    }

    private record Binding(int slot, Expression value) implements Body {
        @Override
        public void run(Frame frame) {
            frame.locals[slot] = value.eval(frame);
        }
    }

    private static final class Compiler {
        private final Map<String, Definition> definitions;
        private final ToDoubleFunction<String> keyword;
        private final List<String> calls = new ArrayList<>();
        private int slots;

        Compiler(Map<String, Definition> definitions, ToDoubleFunction<String> keyword) {
            this.definitions = definitions;
            this.keyword = keyword;
        }

        Body body(Form form, Map<String, Integer> scope) {
            if (form.startsWith("let*")) {
                Map<String, Integer> inner = new HashMap<>(scope);
                Binding[] bindings = bindings(form.at(1), inner);
                Body result = body(form.at(2), inner);
                return frame -> {
                    for (Binding binding : bindings) binding.run(frame);
                    result.run(frame);
                };
            }
            List<Form> expressions = form.startsWith("values")
                    ? form.forms().subList(1, form.forms().size()) : List.of(form);
            if (expressions.isEmpty() || expressions.size() > MAX_VALUES) {
                throw new IllegalArgumentException("Unsupported number of Lisp result values");
            }
            Expression[] results = expressions.stream().map(node -> expression(node, scope)).toArray(Expression[]::new);
            return frame -> {
                for (int index = 0; index < results.length; index++) {
                    frame.values[index] = results[index].eval(frame);
                }
            };
        }

        private Binding[] bindings(Form form, Map<String, Integer> scope) {
            List<Binding> bindings = new ArrayList<>();
            for (Form entry : form.forms()) {
                Expression value = expression(entry.at(1), scope);
                int slot = slots++;
                scope.put(entry.at(0).symbol(), slot);
                bindings.add(new Binding(slot, value));
            }
            return bindings.toArray(Binding[]::new);
        }

        private Expression expression(Form form, Map<String, Integer> scope) {
            if (form.atom() != null) {
                String atom = form.atom();
                Integer slot = scope.get(atom);
                if (slot != null) return frame -> frame.locals[slot];
                double value = switch (atom) {
                    case "t" -> 1;
                    case "nil" -> Double.NaN;
                    case "pi" -> Math.PI;
                    default -> atom.startsWith(":") ? keyword.applyAsDouble(atom.substring(1)) : Double.parseDouble(atom);
                };
                return frame -> value;
            }
            String op = form.at(0).symbol();
            if (op.equals("let*")) {
                Map<String, Integer> inner = new HashMap<>(scope);
                Binding[] bindings = bindings(form.at(1), inner);
                Expression value = expression(form.at(2), inner);
                return sequence(bindings, value);
            }
            if (op.equals("cond")) {
                Expression result = frame -> Double.NaN;
                for (int index = form.forms().size() - 1; index >= 1; index--) {
                    Form clause = form.at(index);
                    result = branch(expression(clause.at(0), scope), expression(clause.at(1), scope), result);
                }
                return result;
            }
            Expression[] args = form.forms().stream().skip(1)
                    .map(arg -> expression(arg, scope)).toArray(Expression[]::new);
            if (definitions.containsKey(op)) return invoke(op, args);
            switch (op) {
                case "if" -> requireArity(op, args, 3);
                case "not", "abs", "sqrt", "sin", "cos", "asin", "floor" -> requireArity(op, args, 1);
                case "mod", "atan", "<", "<=", ">", ">=", "=", "eq" -> requireArity(op, args, 2);
                default -> { }
            }
            return switch (op) {
                case "if" -> branch(args[0], args[1], args[2]);
                case "not" -> frame -> truth(!isTrue(args[0].eval(frame)));
                case "abs" -> frame -> Math.abs(args[0].eval(frame));
                case "sqrt" -> frame -> Math.sqrt(args[0].eval(frame));
                case "sin" -> frame -> Math.sin(args[0].eval(frame));
                case "cos" -> frame -> Math.cos(args[0].eval(frame));
                case "asin" -> frame -> Math.asin(args[0].eval(frame));
                case "atan" -> frame -> Math.atan2(args[0].eval(frame), args[1].eval(frame));
                case "floor" -> frame -> Math.floor(args[0].eval(frame));
                case "-" -> args.length == 1 ? frame -> -args[0].eval(frame) : fold(op, args);
                default -> fold(op, args);
            };
        }

        private Expression invoke(String name, Expression[] arguments) {
            Definition definition = definitions.get(name);
            if (arguments.length != definition.parameters().size() || calls.contains(name)) {
                throw new IllegalArgumentException("Invalid or recursive Lisp call " + name);
            }
            Map<String, Integer> scope = new HashMap<>();
            Binding[] bindings = new Binding[arguments.length];
            for (int index = 0; index < arguments.length; index++) {
                int slot = slots++;
                scope.put(definition.parameters().get(index), slot);
                bindings[index] = new Binding(slot, arguments[index]);
            }
            calls.add(name);
            Expression result = expression(definition.body(), scope);
            calls.remove(calls.size() - 1);
            return sequence(bindings, result);
        }

        private static void requireArity(String op, Expression[] args, int expected) {
            if (args.length != expected) {
                throw new IllegalArgumentException("Expected " + expected + " operands for " + op);
            }
        }

        private static Expression sequence(Binding[] bindings, Expression value) {
            return frame -> {
                for (Binding binding : bindings) binding.run(frame);
                return value.eval(frame);
            };
        }

        private static Expression branch(Expression condition, Expression yes, Expression no) {
            return frame -> isTrue(condition.eval(frame)) ? yes.eval(frame) : no.eval(frame);
        }

        private static Expression fold(String op, Expression[] args) {
            if (args.length < 2) throw new IllegalArgumentException("Expected two Lisp operands for " + op);
            Expression result = args[0];
            for (int index = 1; index < args.length; index++) {
                result = binary(op, result, args[index]);
            }
            return result;
        }

        private static Expression binary(String op, Expression left, Expression right) {
            return switch (op) {
                case "+" -> frame -> left.eval(frame) + right.eval(frame);
                case "-" -> frame -> left.eval(frame) - right.eval(frame);
                case "*" -> frame -> left.eval(frame) * right.eval(frame);
                case "/" -> frame -> left.eval(frame) / right.eval(frame);
                case "min" -> frame -> Math.min(left.eval(frame), right.eval(frame));
                case "max" -> frame -> Math.max(left.eval(frame), right.eval(frame));
                case "mod" -> frame -> {
                    double value = left.eval(frame);
                    double divisor = right.eval(frame);
                    return value - divisor * Math.floor(value / divisor);
                };
                case "<" -> frame -> truth(left.eval(frame) < right.eval(frame));
                case "<=" -> frame -> truth(left.eval(frame) <= right.eval(frame));
                case ">" -> frame -> truth(left.eval(frame) > right.eval(frame));
                case ">=" -> frame -> truth(left.eval(frame) >= right.eval(frame));
                case "=" -> frame -> truth(left.eval(frame) == right.eval(frame));
                case "eq" -> frame -> truth(Double.compare(left.eval(frame), right.eval(frame)) == 0);
                case "and" -> frame -> {
                    double value = left.eval(frame);
                    return isTrue(value) ? right.eval(frame) : value;
                };
                case "or" -> frame -> {
                    double value = left.eval(frame);
                    return isTrue(value) ? value : right.eval(frame);
                };
                default -> throw new IllegalArgumentException("Unknown Lisp operator " + op);
            };
        }
    }
}
