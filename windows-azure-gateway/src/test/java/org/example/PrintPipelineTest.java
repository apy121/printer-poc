package org.example;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import java.awt.Color;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.junit.jupiter.api.Test;

import javax.print.PrintService;
import java.awt.Graphics2D;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.awt.print.*;
import java.io.ByteArrayOutputStream;
import java.lang.reflect.Proxy;

import static org.junit.jupiter.api.Assertions.*;

class PrintPipelineTest {
    @Test
    void standardPdfKeepsPageSizeAndArtworkCoordinatesDespiteDriverMargins() throws Exception {
        RecordingPrinterJob job = new RecordingPrinterJob() {
            @Override public PageFormat validatePage(PageFormat format) {
                Paper paper = format.getPaper();
                paper.setImageableArea(18, 18, paper.getWidth() - 36, paper.getHeight() - 36);
                format.setPaper(paper);
                return format;
            }

            @Override public void print() throws PrinterException {
                PageFormat format = pages.getPageFormat(0);
                assertEquals(841.9, format.getWidth(), 0.01);
                assertEquals(595.3, format.getHeight(), 0.01);
                BufferedImage canvas = new BufferedImage(900, 650, BufferedImage.TYPE_INT_RGB);
                Graphics2D graphics = canvas.createGraphics();
                try {
                    graphics.setColor(Color.WHITE);
                    graphics.fillRect(0, 0, 900, 650);
                    pages.getPrintable(0).print(graphics, format, 0);
                    // A 40-point square starts 30 points from the PDF's left/bottom edges.
                    // Driver margins must neither shift it inward nor shrink it.
                    assertEquals(Color.BLACK.getRGB(), canvas.getRGB(32, 528));
                    assertEquals(Color.BLACK.getRGB(), canvas.getRGB(68, 563));
                    assertEquals(Color.WHITE.getRGB(), canvas.getRGB(28, 540));
                    assertEquals(Color.WHITE.getRGB(), canvas.getRGB(72, 540));
                } finally {
                    graphics.dispose();
                }
                submitted = true;
            }
        };
        service(job).printPDFToPrinter(pdf(new PDRectangle(841.9f, 595.3f)), "Office");
        assertTrue(job.submitted);
    }

    @Test
    void submitsWithoutTrackingHeaders() throws Exception {
        RecordingPrinterJob job = new RecordingPrinterJob();
        PrintController controller = new PrintController(service(job));
        var response = controller.printJob(new PrintRequest(pdf(PDRectangle.A4), "Office"));
        assertEquals(200, response.getStatusCode().value());
        assertEquals("Print job submitted successfully.", response.getBody());
        assertTrue(job.submitted);
        assertFalse(response.getHeaders().containsKey("X-Print-Job-Id"));
        assertFalse(response.getHeaders().containsKey("Location"));
    }

    @Test
    void rejectsUnsupportedLabelPaperBeforeSubmitting() throws Exception {
        RecordingPrinterJob job = new RecordingPrinterJob() {
            @Override public PageFormat validatePage(PageFormat page) { return new PageFormat(); }
        };
        var response = new PrintController(service(job)).printJob(
                new PrintRequest(pdf(new PDRectangle(216, 144)), "Office"));
        assertEquals(400, response.getStatusCode().value());
        assertFalse(job.submitted);
    }

    @Test
    void rejectsDriverPaperSubstitutionInsteadOfSilentlyResizingStandardPdf() throws Exception {
        RecordingPrinterJob job = new RecordingPrinterJob() {
            @Override public PageFormat validatePage(PageFormat page) { return new PageFormat(); }
        };
        var response = new PrintController(service(job)).printJob(
                new PrintRequest(pdf(new PDRectangle(841.9f, 595.3f)), "Office"));
        assertEquals(400, response.getStatusCode().value());
        assertTrue(response.getBody().contains("actual size"));
        assertFalse(job.submitted);
    }

    @Test
    void respectsDriverPrintableMarginsForLabels() throws Exception {
        RecordingPrinterJob job = new RecordingPrinterJob() {
            @Override public PageFormat validatePage(PageFormat page) {
                Paper paper = page.getPaper();
                paper.setImageableArea(2, 3, 212, 138);
                page.setPaper(paper);
                return page;
            }
        };
        service(job).printPDFToPrinter(pdf(new PDRectangle(216, 144)), "Office");
        assertEquals(2, job.pages.getPageFormat(0).getImageableX());
        assertEquals(3, job.pages.getPageFormat(0).getImageableY());
    }

    @Test
    void mixedPdfUsesBothLayoutsAndLeavesDriverGraphicsUnchanged() throws Exception {
        RecordingPrinterJob job = new RecordingPrinterJob();
        PDFPrintService service = service(job);
        service.printPDFToPrinter(pdf(PDRectangle.A4, new PDRectangle(216, 144),
                new PDRectangle(841.9f, 595.3f)), "Office");
        assertTrue(job.submitted);
        assertEquals(3, job.pages.getNumberOfPages());
        assertEquals(PageFormat.LANDSCAPE, job.pages.getPageFormat(2).getOrientation());
        assertEquals(PDRectangle.A4.getWidth(), job.pages.getPageFormat(0).getWidth());
        assertEquals(216, job.pages.getPageFormat(1).getWidth());
        assertEquals(144, job.pages.getPageFormat(1).getHeight());
        assertThrows(IndexOutOfBoundsException.class, () -> job.pages.getPageFormat(-1));
        assertThrows(IndexOutOfBoundsException.class, () -> job.pages.getPrintable(3));
    }

    @Test
    void controllerPassesExplicitModesToThePrintPipeline() throws Exception {
        for (PrintMode mode : new PrintMode[]{PrintMode.STANDARD, PrintMode.LABEL_3X2}) {
            RecordingPrinterJob job = new RecordingPrinterJob();
            PrintRequest request = new PrintRequest(pdf(new PDRectangle(216, 144), PDRectangle.A4), "Office");
            request.setPrintMode(mode);
            assertEquals(200, new PrintController(service(job)).printJob(request).getStatusCode().value());
            assertEquals(216, job.pages.getPageFormat(0).getWidth());
            assertEquals(mode == PrintMode.STANDARD ? PDRectangle.A4.getWidth() : 216, job.pages.getPageFormat(1).getWidth());
        }
    }

    @Test
    void invalidInputReturns400AndMissingPrinterReturns404() throws Exception {
        PrintController controller = new PrintController(service(new RecordingPrinterJob()));
        assertEquals(400, controller.printJob(new PrintRequest(new byte[]{1, 2, 3}, "Office")).getStatusCode().value());
        assertEquals(400, controller.printJob(new PrintRequest(new byte[]{1}, "  ")).getStatusCode().value());
        assertEquals(400, controller.printJob(new PrintRequest(pdf(), "Office")).getStatusCode().value());
        assertEquals(404, controller.printJob(new PrintRequest(pdf(PDRectangle.A4), "Missing")).getStatusCode().value());
    }

    @Test
    void printerFailureIsNotReportedAsSuccess() throws Exception {
        RecordingPrinterJob job = new RecordingPrinterJob() {
            @Override public void print() throws PrinterException {
                throw new PrinterException("Spooler unavailable");
            }
        };
        assertEquals(500, new PrintController(service(job)).printJob(
                new PrintRequest(pdf(PDRectangle.A4), "Office")).getStatusCode().value());
    }

    private static PDFPrintService service(RecordingPrinterJob job) {
        PrintService printer = (PrintService) Proxy.newProxyInstance(
                PrintService.class.getClassLoader(), new Class<?>[]{PrintService.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getName", "toString" -> "Office";
                    default -> throw new UnsupportedOperationException(method.getName());
                });
        return new PDFPrintService(() -> job, () -> new PrintService[]{printer});
    }

    private static byte[] pdf(PDRectangle... sizes) throws Exception {
        try (PDDocument document = new PDDocument(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            for (PDRectangle size : sizes) {
                PDPage page = new PDPage(size);
                document.addPage(page);
                try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                    content.setNonStrokingColor(Color.BLACK);
                    content.addRect(30, 30, 40, 40);
                    content.fill();
                }
            }
            document.save(output);
            return output.toByteArray();
        }
    }

    private static class RecordingPrinterJob extends PrinterJob {
        Pageable pages;
        boolean submitted;
        String name;

        @Override public void print() throws PrinterException {
            for (int i = 0; i < pages.getNumberOfPages(); i++) {
                BufferedImage canvas = new BufferedImage(900, 900, BufferedImage.TYPE_INT_RGB);
                Graphics2D graphics = canvas.createGraphics();
                graphics.setColor(Color.WHITE);
                graphics.fillRect(0, 0, canvas.getWidth(), canvas.getHeight());
                try {
                    graphics.translate(3, 5);
                    AffineTransform original = graphics.getTransform();
                    Printable printable = pages.getPrintable(i);
                    // Drivers may invoke the same page callback multiple times.
                    for (int repeat = 0; repeat < 2; repeat++) {
                        assertEquals(Printable.PAGE_EXISTS, printable.print(graphics, pages.getPageFormat(i), i));
                        assertEquals(original, graphics.getTransform());
                    }
                    boolean hasInk = false;
                    for (int y = 0; y < canvas.getHeight() && !hasInk; y++) {
                        for (int x = 0; x < canvas.getWidth(); x++) {
                            if (canvas.getRGB(x, y) != Color.WHITE.getRGB()) {
                                hasInk = true;
                                break;
                            }
                        }
                    }
                    assertTrue(hasInk, "PDF artwork must reach the print graphics");
                    assertEquals(Printable.NO_SUCH_PAGE, printable.print(graphics, pages.getPageFormat(i), -1));
                } finally {
                    graphics.dispose();
                }
            }
            submitted = true;
        }

        @Override public void setPrintService(PrintService service) { }
        @Override public void setPageable(Pageable document) { pages = document; }
        @Override public PageFormat defaultPage(PageFormat page) { return new PageFormat(); }
        @Override public PageFormat validatePage(PageFormat page) { return page; }
        @Override public void setPrintable(Printable printable) { fail("Expected Pageable"); }
        @Override public void setPrintable(Printable printable, PageFormat page) { fail("Expected Pageable"); }
        @Override public boolean printDialog() { return false; }
        @Override public PageFormat pageDialog(PageFormat page) { return page; }
        @Override public void setCopies(int copies) { }
        @Override public int getCopies() { return 1; }
        @Override public String getUserName() { return "test"; }
        @Override public void setJobName(String name) { this.name = name; }
        @Override public String getJobName() { return "test"; }
        @Override public void cancel() { }
        @Override public boolean isCancelled() { return false; }
    }
}
