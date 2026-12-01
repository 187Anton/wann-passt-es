package de.anton.wannpasstes;

import io.nayuki.qrcodegen.QrCode;

/**
 * Renders a QR code as inline SVG, generated locally (no external service).
 * Dark modules are drawn as one path; the quiet zone of four modules is part
 * of the view box.
 */
public final class QrCodeSvg {

    static final int QUIET_ZONE = 4;

    private QrCodeSvg() {
    }

    public static String render(String text) {
        QrCode qr = QrCode.encodeText(text, QrCode.Ecc.MEDIUM);
        int size = qr.size + 2 * QUIET_ZONE;
        StringBuilder path = new StringBuilder();
        for (int y = 0; y < qr.size; y++) {
            for (int x = 0; x < qr.size; x++) {
                if (qr.getModule(x, y)) {
                    path.append('M').append(x + QUIET_ZONE).append(',').append(y + QUIET_ZONE).append("h1v1h-1z");
                }
            }
        }
        return "<svg xmlns=\"http://www.w3.org/2000/svg\" class=\"qr__code\" viewBox=\"0 0 " + size + " " + size
                + "\" shape-rendering=\"crispEdges\" aria-hidden=\"true\" focusable=\"false\">"
                + "<rect width=\"100%\" height=\"100%\" fill=\"#FFFFFF\"/>"
                + "<path fill=\"#243247\" d=\"" + path + "\"/></svg>";
    }
}
