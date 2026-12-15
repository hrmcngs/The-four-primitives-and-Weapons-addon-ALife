import java.util.HashMap;
import com.example.mawalife.entity.SwordsmanLoadouts;
import com.example.mawalife.entity.SwordsmanLoadouts.Loadout;
import static com.example.mawalife.entity.SwordsmanLoadouts.Weapon.*;

public final class SwordsmanLoadoutsTest {
    public static void main(String[] args) {
        var counts = new HashMap<Loadout, Integer>();
        for (int ticket = 0; ticket < SwordsmanLoadouts.TOTAL_WEIGHT; ticket++) {
            var loadout = SwordsmanLoadouts.roll(ticket);
            if (!SwordsmanLoadouts.allowed(loadout.main(), loadout.off())) throw new AssertionError("Invalid pair");
            counts.merge(loadout, 1, Integer::sum);
        }
        var expected = java.util.Map.of(new Loadout(TANTO,TANTO),30, new Loadout(KATANA,null),30,
                new Loadout(KATANA,TANTO),15, new Loadout(TANTO,KATANA),15,
                new Loadout(TANTO,null),5, new Loadout(KATANA,KATANA),5);
        if (!counts.equals(expected)) throw new AssertionError("Incorrect probabilities: " + counts);
        for (int ticket : new int[]{-1, SwordsmanLoadouts.TOTAL_WEIGHT}) {
            try { SwordsmanLoadouts.roll(ticket); throw new AssertionError("Invalid ticket accepted"); }
            catch (IllegalArgumentException expectedError) {}
        }
        System.out.println("PASS exact loadout weights: 30/30/15/15/5/5; no odachi");
    }
}
