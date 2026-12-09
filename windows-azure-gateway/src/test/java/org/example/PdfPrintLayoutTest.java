package org.example;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.junit.jupiter.api.Test;

import java.awt.print.PageFormat;
import java.awt.print.Paper;
import java.io.ByteArrayOutputStream;

import static org.junit.jupiter.api.Assertions.*;

class PdfPrintLayoutTest {
    private final PageFormat driverDefault = driverDefault();

    @Test
    void threeByTwoUsesAugust18LabelSettings() {
        PdfPrintLayout layout = layout(216, 144);
        assertTrue(layout.isLabel());
        assertEquals(203, layout.getDpi());
        assertEquals(216, layout.getPageFormat().getWidth());
        assertEquals(144, layout.getPageFormat().getHeight());
        assertEquals(0, layout.getPageFormat().getImageableX());
        assertEquals(0, layout.getPageFormat().getImageableY());
        assertEquals(216, layout.getPageFormat().getImageableWidth());
        assertEquals(144, layout.getPageFormat().getImageableHeight());
        assertEquals(PageFormat.PORTRAIT, layout.getPageFormat().getOrientation());
    }

    @Test
    void a4LetterAndOtherLabelSizesRetainStandardSettings() {
        for (PDRectangle size : new PDRectangle[]{PDRectangle.A4, PDRectangle.LETTER,
                new PDRectangle(288, 432), new PDRectangle(144, 216)}) {
            PdfPrintLayout layout = PdfPrintLayout.forPage(new PDPage(size), driverDefault);
            assertFalse(layout.isLabel());
            assertEquals(300, layout.getDpi());
            assertEquals(driverDefault.getWidth(), layout.getPageFormat().getWidth());
            assertEquals(driverDefault.getHeight(), layout.getPageFormat().getHeight());
            assertEquals(driverDefault.getImageableX(), layout.getPageFormat().getImageableX());
            assertEquals(driverDefault.getImageableY(), layout.getPageFormat().getImageableY());
            assertEquals(driverDefault.getImageableWidth(), layout.getPageFormat().getImageableWidth());
            assertEquals(driverDefault.getImageableHeight(), layout.getPageFormat().getImageableHeight());
            assertEquals(driverDefault.getOrientation(), layout.getPageFormat().getOrientation());
        }
    }

    @Test
    void toleratesDimensionRoundingWithoutMatchingLargerLabels() {
        assertTrue(layout(215.5f, 144.5f).isLabel());
        assertFalse(layout(218, 144).isLabel());
        assertFalse(layout(216, 146).isLabel());
    }

    @Test
    void recognizesRotatedThreeByTwoPages() {
        for (int rotation : new int[]{90, 270}) {
            PDPage page = new PDPage(new PDRectangle(144, 216));
            page.setRotation(rotation);
            assertTrue(PdfPrintLayout.forPage(page, driverDefault).isLabel());
        }
        PDPage page = new PDPage(new PDRectangle(216, 144));
        page.setRotation(90);
        assertFalse(PdfPrintLayout.forPage(page, driverDefault).isLabel());
    }

    @Test
    void usesVisibleCropRatherThanMediaBox() {
        PDPage page = new PDPage(PDRectangle.A4);
        page.setCropBox(new PDRectangle(216, 144));
        assertTrue(PdfPrintLayout.forPage(page, driverDefault).isLabel());
    }

    @Test
    void accountsForPdfUserUnit() {
        PDPage page = new PDPage(new PDRectangle(108, 72));
        page.setUserUnit(2);
        assertTrue(PdfPrintLayout.forPage(page, driverDefault).isLabel());
        page = new PDPage(new PDRectangle(216, 144));
        page.setUserUnit(2);
        assertFalse(PdfPrintLayout.forPage(page, driverDefault).isLabel());
    }

    @Test
    void mixedPdfRetainsIndependentModesAfterLoading() throws Exception {
        byte[] bytes;
        try (PDDocument document = new PDDocument();
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            document.addPage(new PDPage(PDRectangle.A4));
            document.addPage(new PDPage(new PDRectangle(216, 144)));
            document.addPage(new PDPage(PDRectangle.LETTER));
            document.save(output);
            bytes = output.toByteArray();
        }
        try (PDDocument document = PDDocument.load(bytes)) {
            assertEquals(300, PdfPrintLayout.forPage(document.getPage(0), driverDefault).getDpi());
            assertEquals(203, PdfPrintLayout.forPage(document.getPage(1), driverDefault).getDpi());
            assertEquals(300, PdfPrintLayout.forPage(document.getPage(2), driverDefault).getDpi());
        }
    }

    @Test
    void layoutsDoNotMutateOrShareTheDriverDefault() {
        double width = driverDefault.getWidth();
        PdfPrintLayout layout = layout(595, 842);
        driverDefault.setOrientation(PageFormat.PORTRAIT);
        PageFormat returned = layout.getPageFormat();
        assertEquals(width, returned.getWidth());
        returned.setOrientation(PageFormat.PORTRAIT);
        assertEquals(width, layout.getPageFormat().getWidth());
        layout(216, 144);
        assertEquals(PageFormat.PORTRAIT, driverDefault.getOrientation());
    }

    @Test
    void standardPagesFollowVisibleOrientationInBothModes() {
        for (PrintMode mode : new PrintMode[]{PrintMode.AUTO, PrintMode.STANDARD}) {
            for (int rotation : new int[]{0, 90, 180, 270}) {
                PDPage page = new PDPage(new PDRectangle(841.9f, 595.3f));
                page.setRotation(rotation);
                PageFormat format = PdfPrintLayout.forPage(page, driverDefault, mode).getPageFormat();
                assertEquals(rotation % 180 == 0 ? PageFormat.LANDSCAPE : PageFormat.PORTRAIT,
                        format.getOrientation());
                assertEquals(612, format.getPaper().getWidth());
                assertEquals(792, format.getPaper().getHeight());
            }
            PageFormat landscapeDefault = (PageFormat) driverDefault.clone();
            landscapeDefault.setOrientation(PageFormat.LANDSCAPE);
            assertEquals(PageFormat.PORTRAIT, PdfPrintLayout.forPage(new PDPage(PDRectangle.A4),
                    landscapeDefault, mode).getPageFormat().getOrientation());
            PDPage cropped = new PDPage(PDRectangle.A4);
            cropped.setCropBox(new PDRectangle(500, 300));
            assertEquals(PageFormat.LANDSCAPE,
                    PdfPrintLayout.forPage(cropped, driverDefault, mode).getPageFormat().getOrientation());
        }
    }

    private PdfPrintLayout layout(float width, float height) {
        return PdfPrintLayout.forPage(new PDPage(new PDRectangle(width, height)), driverDefault);
    }

    private static PageFormat driverDefault() {
        Paper paper = new Paper();
        paper.setSize(612, 792);
        paper.setImageableArea(18, 24, 576, 744);
        PageFormat format = new PageFormat();
        format.setPaper(paper);
        format.setOrientation(PageFormat.PORTRAIT);
        return format;
    }
}
