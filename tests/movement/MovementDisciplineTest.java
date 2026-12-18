package com.example.mawalife.entity.ai;
import java.nio.file.*;
import java.util.*;

public final class MovementDisciplineTest {
    static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
    public static void main(String[] args)throws Exception{
        var keywords=new HashMap<String,Double>();
        var programs=LispProgram.compile(Files.readString(Path.of(args[0])),name->keywords.computeIfAbsent(name,k->(double)keywords.size()));
        var frame=new LispProgram.Frame();
        programs.get("footwork").run(frame,3.15,3.8,0,1,0);
        check(frame.get(1)==0 && frame.get(2)==0,"Recovery must not circle the target");
        programs.get("footwork").run(frame,3.15,3.8,0,Double.NaN,0);
        check(frame.get(2)>0,"Deliberate sidestep window");
        programs.get("footwork").run(frame,3.15,3.8,0,Double.NaN,12);
        check(frame.get(2)==0,"Sidestep must stop between bursts");
        programs.get("footwork").run(frame,1,3.8,0,1,0);
        check(frame.get(1)>=-.25,"Close retreat stays bounded");
        double hold=keywords.computeIfAbsent("hold",k->(double)keywords.size());
        programs.get("keep-moving").run(frame,keywords.get("approach"),hold,1);
        check(!LispProgram.isTrue(frame.get(0)),"Holding stance must cancel old pursuit");
        System.out.println("PASS full movement Lisp: stationary recovery, bounded sidestep bursts, pursuit cancellation");
    }
}
