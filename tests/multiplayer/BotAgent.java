import java.lang.instrument.Instrumentation;
import java.net.URLClassLoader;
import java.nio.file.*;
import java.util.*;

/** テスト用のサーバーにだけ付ける。起動が済んだらボットの処理を、サーバーとは別のスレッドで始める */
public final class BotAgent {
    private static void expose(Instrumentation inst, Module from, Module to) {
        if (!from.isNamed()) return;
        Map<String, Set<Module>> packages = new HashMap<>();
        for (String name : from.getPackages()) packages.put(name, Set.of(to));
        inst.redefineModule(from, Set.of(), packages, packages, Set.of(), Map.of());
    }

    public static void premain(String output, Instrumentation inst) {
        Thread thread = new Thread(() -> {
            String result;
            Object server = null;
            try {
                server = waitForServer(inst);
                ClassLoader game = server.getClass().getClassLoader();
                var jar = BotAgent.class.getProtectionDomain().getCodeSource().getLocation();
                URLClassLoader bots = new URLClassLoader(new java.net.URL[] {jar}, game) {
                    @Override protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                        if (!name.startsWith("Bot")) return super.loadClass(name, resolve);
                        synchronized (getClassLoadingLock(name)) {
                            Class<?> loaded = findLoadedClass(name);
                            return loaded != null ? loaded : findClass(name);
                        }
                    }
                };
                Set<Module> modules = new HashSet<>();
                for (Class<?> loaded : inst.getAllLoadedClasses()) {
                    String name = loaded.getName();
                    if (name.startsWith("net.minecraft.") || name.startsWith("net.minecraftforge.") || name.startsWith("com.example.mawalife."))
                        modules.add(loaded.getModule());
                }
                for (Module module : modules) expose(inst, module, bots.getUnnamedModule());
                Thread.currentThread().setContextClassLoader(bots);
                result = (String) Class.forName("BotScenarios", true, bots)
                        .getMethod("run", Class.forName("net.minecraft.server.MinecraftServer", false, game)).invoke(null, server);
            } catch (Throwable failure) {
                Throwable cause = failure instanceof java.lang.reflect.InvocationTargetException ? failure.getCause() : failure;
                var trace = new java.io.StringWriter();
                cause.printStackTrace(new java.io.PrintWriter(trace));
                result = "FAIL\n" + trace;
            }
            try { Files.writeString(Path.of(output), result); }
            catch (Exception failure) { failure.printStackTrace(); }
            try { if (server != null) server.getClass().getMethod("halt", boolean.class).invoke(server, false); }
            catch (Exception failure) { failure.printStackTrace(); }
        }, "bots");
        thread.setDaemon(true);
        thread.start();
    }

    private static Object waitForServer(Instrumentation inst) throws Exception {
        for (int attempt = 0; attempt < 480; attempt++) {
            for (Class<?> hooks : inst.getAllLoadedClasses()) {
                if (!hooks.getName().equals("net.minecraftforge.server.ServerLifecycleHooks")) continue;
                expose(inst, hooks.getModule(), BotAgent.class.getModule());
                Object server = hooks.getMethod("getCurrentServer").invoke(null);
                if (server == null) continue;
                var ticks = server.getClass().getMethod("getTickCount");
                expose(inst, ticks.getDeclaringClass().getModule(), BotAgent.class.getModule());
                if (((Number) ticks.invoke(server)).intValue() >= 5) return server;
            }
            Thread.sleep(250);
        }
        throw new IllegalStateException("Server startup timed out");
    }
}
