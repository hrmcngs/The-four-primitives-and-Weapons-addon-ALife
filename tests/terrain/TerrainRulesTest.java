package com.example.mawalife.entity.ai;
import java.nio.file.Files;
import java.nio.file.Path;

public final class TerrainRulesTest {
    static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
    public static void main(String[] args) throws Exception {
        var programs = LispProgram.compile(Files.readString(Path.of(args[0])), name -> switch(name) { case "retreat" -> 0; case "hold" -> 1; default -> throw new AssertionError(name); });
        var frame = new LispProgram.Frame();
        for (int i = 0; i < 9; i++) {
            programs.get("terrain-candidate").run(frame, 5, 0, i);
            check(Math.hypot(frame.get(0),frame.get(1)) <= 2.75001, "Bounded sensing radius");
        }
        var score = programs.get("terrain-score");
        score.run(frame,1,1,Double.NaN,0,0,0,0,3,3,3,Double.NaN,1,Double.NaN,-1000000);
        check(LispProgram.isTrue(frame.get(1)), "Flat ground accepted");
        score.run(frame,1,1,1,0,0,0,0,3,3,3,Double.NaN,1,Double.NaN,-1000000);
        check(!LispProgram.isTrue(frame.get(1)), "Hazard refused");
        score.run(frame,1,1,Double.NaN,2,0,0,0,3,3,3,Double.NaN,1,Double.NaN,-1000000);
        check(!LispProgram.isTrue(frame.get(1)), "Cliff refused");
        score.run(frame,1,1,Double.NaN,0,1,0,0,3,3,3,Double.NaN,1,Double.NaN,-1000000);
        check(LispProgram.isTrue(frame.get(1)), "Walking up one block allowed");
        score.run(frame,1,1,Double.NaN,0,1,0,0,3,3,3,Double.NaN,1,1,-1000000);
        check(!LispProgram.isTrue(frame.get(1)), "Burst into a step refused");
        score.run(frame,1,1,Double.NaN,0,0,0,0,2,3,3,1,1,Double.NaN,-1000000);
        check(!LispProgram.isTrue(frame.get(1)), "Retreat must not move closer to enemy");
        programs.get("terrain-escape").run(frame,1,1,Double.NaN,Double.NaN);
        check(LispProgram.isTrue(frame.get(0)),"Escape existing danger");
        programs.get("terrain-escape").run(frame,Double.NaN,1,Double.NaN,Double.NaN);
        check(!LispProgram.isTrue(frame.get(0)),"Do not enter new danger");
        programs.get("terrain-escape").run(frame,1,1,Double.NaN,1);
        check(!LispProgram.isTrue(frame.get(0)),"Do not re-enter danger after reaching safety");
        System.out.println("PASS Lisp terrain: bounded candidates, hazards, cliffs, step/burst distinction, retreat direction");
    }
}
