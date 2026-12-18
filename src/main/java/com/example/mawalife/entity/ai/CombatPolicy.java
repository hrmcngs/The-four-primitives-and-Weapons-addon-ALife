package com.example.mawalife.entity.ai;

import com.example.mawalife.MawAlifeAddon;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** Loads the AI's Lisp programs once and binds them to the game-facing code. */
public final class CombatPolicy {
    enum Action {
        RETREAT, WINDUP, HOLD_GUARD, GUARD, FLANK, STRIKE, ZIGZAG, HOLD, DASH,
        APPROACH, FOLLOW_LAST, SCAN, KEEP_PATH, DETOUR, DIRECT, WAYPOINT, ALTERNATE, TEAM_FLANK, WATCH, CHARGE, RELEASE, EVADE
    }

    public enum Function {
        COMBAT_ACTION, COUNTERATTACK_WINDOW, SAFE_TO_COMMIT, CHARGE_RESPONSE, CHARGE_PARAMETERS, TARGET_PRIORITY, GUARD_ON_HIT, GUARD_PARAMETERS, DODGE_PARAMETERS, DASH_PARAMETERS,
        DASH_AFTER_DODGE, LOST_TARGET_ACTION, PROJECTILE_CANDIDATE, PROJECTILE_SAMPLE_DELAY, LEGACY_ATTACK, LEGACY_HIT,
        FILTER_VELOCITY, RELATIVE_MOTION, PURSUIT_LEAD, STRIKE_LEAD, PURSUIT_SPEED, PREDICTION,
        MANEUVER, MANEUVER_ROUTE, ZIGZAG_TURN_DELAY, KEEP_MOVING, TRAVEL_SPEED, FOOTWORK, DODGE_DIRECTION, SCAN_HEADING, ROUTE_PLAN, ROUTE_FEEDBACK,
        VISION_MAX_RANGE, VISION_CANDIDATE, VISION_DISTANCE, FIELD_OF_VIEW,
        PERCEPTION_SAMPLE, MEMORY_EXPIRED, MEMORY_LENGTH, SPOTTING_DELAY, NOISE_TURN,
        INVESTIGATION_START, INVESTIGATION_UPDATE, INVESTIGATION_LOOK,
        SOUND_SCORE, SOUND_PRIORITY, SQUAD_PARAMETERS, SQUAD_PRIORITY, SQUAD_FLANK,
        SWEEP_POSITION, INVESTIGATE_SWEEP, TERRAIN_CANDIDATE, TERRAIN_SCORE, TERRAIN_ROUTE_SAFE, TERRAIN_ESCAPE, TERRAIN_PRIORITY, TERRAIN_HAZARD, RETREAT_MEMORY;

        private final LispProgram program;

        Function() {
            String name = name().toLowerCase(Locale.ROOT).replace('_', '-');
            program = PROGRAMS.get(name);
            if (program == null) {
                throw new IllegalStateException("Missing Lisp AI function " + name);
            }
        }
    }

    private static final Map<String, String> LISP_FILES = Map.of(
            "combat", "swordsman-combat.lisp",
            "movement", "swordsman-movement.lisp",
            "perception", "swordsman-perception.lisp",
            "squad", "swordsman-squad.lisp",
            "terrain", "swordsman-terrain.lisp");

    private static final Map<String, LispProgram> PROGRAMS = loadPrograms();
    private static final Action[] ACTIONS = Action.values();

    private CombatPolicy() {}

    public static void initialize() {
        Function.values();
    }

    public static double flag(boolean value) {
        return LispProgram.truth(value);
    }

    public static final class Context {
        private final LispProgram.Frame frame = new LispProgram.Frame();

        public Context run(Function function, double... arguments) {
            function.program.run(frame, arguments);
            return this;
        }

        public double number(int index) {
            return frame.get(index);
        }

        public boolean test(int index) {
            return LispProgram.isTrue(number(index));
        }

        Action action() {
            double result = number(0);
            int index = (int) result;
            if (result != index || index < 0 || index >= ACTIONS.length) {
                throw new IllegalStateException("Invalid Lisp AI action " + result);
            }
            return ACTIONS[index];
        }
    }

    private static Map<String, LispProgram> loadPrograms() {
        String directory = "/assets/" + MawAlifeAddon.MODID + "/ai/";
        Map<String, LispProgram> result = new HashMap<>();
        for (var script : LISP_FILES.entrySet()) {
            String location = directory + script.getValue();
            try {
                String source = readBundled(location);
                LispProgram.compile(source, keyword -> Action.valueOf(
                        keyword.toUpperCase(Locale.ROOT).replace('-', '_')).ordinal()).forEach((name, program) -> {
                    if (result.putIfAbsent(name, program) != null) {
                        throw new IllegalArgumentException("Duplicate Lisp AI function " + name);
                    }
                });
            } catch (IOException | IllegalArgumentException error) {
                throw new IllegalStateException("Cannot load Lisp AI " + script.getKey() + " from " + location, error);
            }
        }
        return Map.copyOf(result);
    }

    private static String readBundled(String path) throws IOException {
        try (InputStream resource = CombatPolicy.class.getResourceAsStream(path)) {
            if (resource == null) throw new IOException("Missing resource");
            return new String(resource.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
