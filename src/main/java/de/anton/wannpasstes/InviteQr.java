package de.anton.wannpasstes;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.WriterException;
import com.google.zxing.qrcode.QRCodeWriter;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Base64;

final class InviteQr {

    private InviteQr() {
    }

    static String pngDataUri(String link) {
        try {
            var matrix = new QRCodeWriter().encode(link, BarcodeFormat.QR_CODE, 216, 216);
            var image = new BufferedImage(matrix.getWidth(), matrix.getHeight(), BufferedImage.TYPE_BYTE_BINARY);
            for (int y = 0; y < matrix.getHeight(); y++) {
                for (int x = 0; x < matrix.getWidth(); x++) {
                    if (!matrix.get(x, y)) {
                        image.setRGB(x, y, 0xFFFFFF);
                    }
                }
            }
            var output = new ByteArrayOutputStream();
            ImageIO.write(image, "png", output);
            return "data:image/png;base64," + Base64.getEncoder().encodeToString(output.toByteArray());
        } catch (IOException | WriterException exception) {
            throw new IllegalStateException("Could not encode the invite link", exception);
        }
    }
}
