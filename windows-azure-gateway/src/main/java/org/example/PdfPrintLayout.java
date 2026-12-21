package org.example;

import org.apache.pdfbox.pdmodel.PDPage;

import java.awt.print.PageFormat;
import java.awt.print.Paper;
import java.awt.print.PrinterJob;

/** Chooses the existing label or standard behavior from a PDF page's visible size. */
final class PdfPrintLayout {
    private static final double LABEL_WIDTH = 216.0;
    private static final double LABEL_HEIGHT = 144.0;
    // Allow small rounding differences in PDF dimensions (one point = 1/72 inch).
    private static final double SIZE_TOLERANCE = 1.0;

    private final PageFormat pageFormat;
    private final boolean label;

    private PdfPrintLayout(PageFormat pageFormat, boolean label) {
        this.pageFormat = (PageFormat) pageFormat.clone();
        this.label = label;
    }

    static PdfPrintLayout forPage(PDPage page, PageFormat defaultPageFormat) {
        return forPage(page, defaultPageFormat, PrintMode.AUTO);
    }

    static PdfPrintLayout forPage(PDPage page, PageFormat defaultPageFormat, PrintMode printMode) {
        // PDFRenderer uses CropBox and rotation; match the dimensions it renders.
        double width = page.getCropBox().getWidth() * page.getUserUnit();
        double height = page.getCropBox().getHeight() * page.getUserUnit();
        int rotation = Math.floorMod(page.getRotation(), 360);
        if (rotation == 90 || rotation == 270) {
            double originalWidth = width;
            width = height;
            height = originalWidth;
        }

        boolean label = printMode == PrintMode.LABEL_3X2
                || (printMode != PrintMode.STANDARD && Math.abs(width - LABEL_WIDTH) <= SIZE_TOLERANCE
                && Math.abs(height - LABEL_HEIGHT) <= SIZE_TOLERANCE);
        if (!label) {
            boolean landscape = width > height;
            Paper paper = new Paper();
            paper.setSize(landscape ? height : width, landscape ? width : height);
            // Request the entire sheet; validatePage supplies the hardware margins.
            paper.setImageableArea(0, 0, paper.getWidth(), paper.getHeight());
            PageFormat format = new PageFormat();
            format.setPaper(paper);
            format.setOrientation(landscape ? PageFormat.LANDSCAPE : PageFormat.PORTRAIT);
            return new PdfPrintLayout(format, false);
        }

        Paper paper = new Paper();
        paper.setSize(LABEL_WIDTH, LABEL_HEIGHT);
        paper.setImageableArea(0, 0, LABEL_WIDTH, LABEL_HEIGHT);
        PageFormat format = new PageFormat();
        format.setPaper(paper);
        format.setOrientation(PageFormat.PORTRAIT);
        return new PdfPrintLayout(format, true);
    }

    PdfPrintLayout validatedBy(PrinterJob job) {
        PageFormat supported = job.validatePage(getPageFormat());
        if (Math.abs(supported.getWidth() - pageFormat.getWidth()) > SIZE_TOLERANCE
                || Math.abs(supported.getHeight() - pageFormat.getHeight()) > SIZE_TOLERANCE) {
            throw new IllegalArgumentException(label
                    ? "Selected printer does not support 3 x 2-inch label paper"
                    : "Selected printer does not support the PDF page size/orientation at actual size");
        }
        if (supported.getImageableWidth() <= 0 || supported.getImageableHeight() <= 0) {
            throw new IllegalArgumentException("Selected printer has no printable area for this page");
        }
        return new PdfPrintLayout(supported, label);
    }

    PageFormat getPageFormat() {
        return (PageFormat) pageFormat.clone();
    }

    int getDpi() {
        return label ? 203 : 300;
    }

    boolean isLabel() {
        return label;
    }
}
