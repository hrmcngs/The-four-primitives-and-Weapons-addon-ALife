import com.example.mawalife.entity.SwordsmanAppearance;
import javax.imageio.ImageIO;
import java.io.File;

public final class SwordsmanAppearanceTest {
    static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
    public static void main(String[] args) throws Exception {
        var skin = ImageIO.read(new File(args[0]));
        check(skin.getWidth() == 64 && skin.getHeight() == 64, "Expected Minecraft skin UV layout");
        int hairPixels = 0;
        for (int y = 0; y < 16; y++) for (int x = 0; x < 64; x++) {
            int rgb = skin.getRGB(x, y) & 0xffffff;
            if (SwordsmanAppearance.hairUv(x % 32, y, rgb) && (skin.getRGB(x,y) >>> 24) > 0) hairPixels++;
        }
        check(hairPixels > 100, "Hair mask must cover actual hair");
        for (int y = 11; y < 16; y++) for (int x = 10; x < 14; x++) {
            check(!SwordsmanAppearance.hairUv(x, y, skin.getRGB(x, y)), "Do not recolor face/eyes as hair");
        }
        check(!SwordsmanAppearance.irisUv(9, 13) && !SwordsmanAppearance.irisUv(14, 13), "Eye whites stay unchanged");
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
