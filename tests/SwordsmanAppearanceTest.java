import com.example.mawalife.entity.SwordsmanAppearance;
import javax.imageio.ImageIO;
import java.io.File;

public final class SwordsmanAppearanceTest {
    static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
    public static void main(String[] args) throws Exception {
        var skin = ImageIO.read(new File(args[0]));
        check(skin.getWidth() == 64 && skin.getHeight() == 64, "Expected Minecraft skin UV layout");
        int[][] baseFaces = {{8,8,8,8},{20,20,8,12},{44,20,3,12},{36,52,3,12},{4,20,4,12},{20,52,4,12}};
        for (int[] rect : baseFaces) for (int y=rect[1]; y<rect[1]+rect[3]; y++) for (int x=rect[0]; x<rect[0]+rect[2]; x++) {
            check((skin.getRGB(x,y) >>> 24)==255,"Visible front faces must not contain transparent holes");
        }
var reference=ImageIO.read(new File(args[1]));
int[][] preserved={{0,0,64,16},{40,30,14,2},{32,62,14,2}};
for(int[] rect:preserved)for(int y=rect[1];y<rect[1]+rect[3];y++)for(int x=rect[0];x<rect[0]+rect[2];x++)check(skin.getRGB(x,y)==reference.getRGB(x,y),"Preserve supplied head and hands pixel for pixel");
        int[][] layers={{20,36,8,12},{44,36,3,12},{52,52,3,12},{4,36,4,12},{4,52,4,12}};
        for(int[] rect:layers){int painted=0,clear=0;for(int y=rect[1];y<rect[1]+rect[3];y++)for(int x=rect[0];x<rect[0]+rect[2];x++){if((skin.getRGB(x,y)>>>24)>0)painted++;else clear++;}check(painted>0&&clear>0,"Clothing layers need relief and exposed base pixels");}
        for(int x:new int[]{10,13})for(int y:new int[]{14})check(SwordsmanAppearance.irisUv(x,y) && (skin.getRGB(x,y)>>>24)==255,"Iris pixels must exist");
        int cheek=skin.getRGB(12,12);
        check(cheek==reference.getRGB(12,12),"Keep the supplied complexion");
        int clothShade=skin.getRGB(20,23)&255,clothLight=skin.getRGB(25,23)&255;
        check(clothLight-clothShade>=20,"Black clothing needs visible fold contrast");
        int hairPixels = 0;
        for (int y = 0; y < 16; y++) for (int x = 0; x < 64; x++) {
            int rgb = skin.getRGB(x, y) & 0xffffff;
            if (SwordsmanAppearance.hairUv(x % 32, y, rgb) && (skin.getRGB(x,y) >>> 24) > 0) hairPixels++;
        }
        check(hairPixels > 100, "Hair mask must cover actual hair");
        for (int y = 13; y < 16; y++) for (int x = 9; x < 15; x++) {
            check(!SwordsmanAppearance.hairUv(x, y, skin.getRGB(x, y)), "Do not recolor face/eyes as hair");
        }
        check(!SwordsmanAppearance.irisUv(9, 13) && !SwordsmanAppearance.irisUv(14, 13) && !SwordsmanAppearance.irisUv(10, 13), "Eye whites and lower eyelids stay unchanged");
        for (int hair : SwordsmanAppearance.HAIR) {
            check(SwordsmanAppearance.hairPixel(0x202020, hair) != SwordsmanAppearance.hairPixel(0x404040, hair),
                    "Preserve original shading");
        }
        check(SwordsmanAppearance.clamp(-5, 3) == 0 && SwordsmanAppearance.clamp(999, 3) == 2, "Clamp invalid saved indices");
        check(SwordsmanAppearance.HAIR.length * SwordsmanAppearance.EYES.length * SwordsmanAppearance.LENGTHS == 90,
                "90 bounded combinations");
        System.out.println("PASS actual skin UV masks, face preservation, shading, palette bounds (90 combinations)");
    }
}
