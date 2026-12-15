package de.cayu.cms.core.common;

import io.nayuki.qrcodegen.QrCode;

/** A QR code as SVG — made here, so nothing is loaded from outside: the link to the authenticator app in the admin, the contact card on the website. */
public final class QrCodes {

    /** White space around the code, in modules (the standard asks for 4). */
    private static final int BORDER = 4;

    private QrCodes() {
    }

    public static String svg(final String text) {
        final QrCode qr = QrCode.encodeText(text, QrCode.Ecc.MEDIUM);
        final int size = qr.size + BORDER * 2;
        final StringBuilder path = new StringBuilder();
        for (int y = 0; y < qr.size; y++) {
            for (int x = 0; x < qr.size; x++) {
                if (qr.getModule(x, y)) {
                    path.append('M').append(x + BORDER).append(',').append(y + BORDER).append("h1v1h-1z");
                }
            }
        }
        return "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 " + size + " " + size + "\" shape-rendering=\"crispEdges\">"
                + "<rect width=\"100%\" height=\"100%\" fill=\"#fff\"/><path d=\"" + path + "\" fill=\"#000\"/></svg>";
    }
}
