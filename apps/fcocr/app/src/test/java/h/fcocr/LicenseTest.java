package h.fcocr;

import org.junit.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.Assert.assertEquals;

public class LicenseTest {
    private static final String CODE = "ABCDEF0123456789";

    @Test
    public void normalizeKeepsHex() {
        assertEquals(CODE, License.normalizeHex("abcd-ef01-2345-6789"));
        assertEquals(CODE, License.normalizeHex("ABCD EF01 2345 6789"));
    }

    @Test
    public void fixedKeyMatchesDevice() throws Exception {
        byte[] secret = secret();
        String card = License.fixedCanonical(secret, CODE);
        assertEquals("ABCDEF0123456789.DCFBECCE232B4D9065D2EE874E0D5A57", card);
        assertEquals("ok", License.judge(secret, card, CODE));
        assertEquals("device", License.judge(secret, card, "0123456789ABCDEF"));
        assertEquals("bad", License.judge(secret, card + "A", CODE));
    }

    @Test
    public void trialLastsThreeHours() {
        long start = 1_796_204_000_000L;
        assertEquals("ok", License.trialJudge(start + 2 * 3600_000L, start, start));
        assertEquals("expired", License.trialJudge(start + 3 * 3600_000L, start, start));
        assertEquals("expired", License.trialJudge(start + 60_000L, start, start + 3 * 3600_000L));
    }

    private static byte[] secret() throws Exception {
        Path[] paths = new Path[]{
            Path.of("src/main/assets/license_secret.txt"),
            Path.of("app/src/main/assets/license_secret.txt"),
            Path.of("apps/fcocr/app/src/main/assets/license_secret.txt")
        };
        for (int i = 0; i < paths.length; i++) {
            if (!Files.isRegularFile(paths[i])) continue;
            String text = Files.readString(paths[i]).trim();
            return License.decodeHex(text);
        }
        throw new IllegalStateException("找不到 license_secret.txt");
    }
}
