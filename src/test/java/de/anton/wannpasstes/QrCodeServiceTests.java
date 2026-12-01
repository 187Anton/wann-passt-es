package de.anton.wannpasstes;

import com.google.zxing.BinaryBitmap;
import com.google.zxing.MultiFormatReader;
import com.google.zxing.RGBLuminanceSource;
import com.google.zxing.common.HybridBinarizer;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The QR code is generated locally and contains exactly the join link. */
class QrCodeServiceTests {

    private final QrCodeService service = new QrCodeService();

    @Test
    void encodesAndDecodesTheJoinLink() throws Exception {
        String link = "https://random-words.trycloudflare.com/join/AbCdEfGhIjKlMnOpQrStUv";

        byte[] png = service.png(link);
        assertTrue(png.length > 0);
        // PNG signature
        assertEquals((byte) 0x89, png[0]);
        assertEquals('P', png[1]);

        BufferedImage image = ImageIO.read(new ByteArrayInputStream(png));
        int[] pixels = new int[image.getWidth() * image.getHeight()];
        image.getRGB(0, 0, image.getWidth(), image.getHeight(), pixels, 0, image.getWidth());

        BinaryBitmap bitmap = new BinaryBitmap(new HybridBinarizer(
                new RGBLuminanceSource(image.getWidth(), image.getHeight(), pixels)));
        String decoded = new MultiFormatReader().decode(bitmap).getText();

        assertEquals(link, decoded);
    }
}
