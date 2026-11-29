package org.example;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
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
    void returnsQueryableGatewayJobIdAndAssignsItToTheDriverJob() throws Exception {
        RecordingPrinterJob job = new RecordingPrinterJob();
        PrintJobRegistry jobs = new PrintJobRegistry();
        PrintController controller = new PrintController(service(job), jobs);
        var response = controller.printJob(new PrintRequest(pdf(PDRectangle.A4), "Office"));
        String id = response.getHeaders().getFirst("X-Print-Job-Id");
        assertNotNull(id);
        assertEquals("gateway-" + id, job.name);
        assertEquals("/api/v1/print/job/status/" + id, response.getHeaders().getFirst("Location"));
        assertEquals(PrintJobRegistry.Status.SUBMITTED, jobs.get(id).status());
        assertEquals(jobs.get(id), controller.getPrintJobStatus(id).getBody());
    }

    @Test
    void rejectsUnsupportedLabelPaperBeforeSubmitting() throws Exception {
        RecordingPrinterJob job = new RecordingPrinterJob() {
            @Override public PageFormat validatePage(PageFormat page) { return new PageFormat(); }
        };
        var response = new PrintController(service(job), new PrintJobRegistry()).printJob(
                new PrintRequest(pdf(new PDRectangle(216, 144)), "Office"));
        assertEquals(400, response.getStatusCode().value());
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
        service.printPDFToPrinter(pdf(PDRectangle.A4, new PDRectangle(216, 144)), "Office");
        assertTrue(job.submitted);
        assertEquals(2, job.pages.getNumberOfPages());
        assertEquals(612, job.pages.getPageFormat(0).getWidth());
        assertEquals(216, job.pages.getPageFormat(1).getWidth());
        assertEquals(144, job.pages.getPageFormat(1).getHeight());
        assertThrows(IndexOutOfBoundsException.class, () -> job.pages.getPageFormat(-1));
        assertThrows(IndexOutOfBoundsException.class, () -> job.pages.getPrintable(2));
    }

    @Test
    void controllerPassesExplicitModesToThePrintPipeline() throws Exception {
        for (PrintMode mode : new PrintMode[]{PrintMode.STANDARD, PrintMode.LABEL_3X2}) {
            RecordingPrinterJob job = new RecordingPrinterJob();
            PrintRequest request = new PrintRequest(pdf(new PDRectangle(216, 144), PDRectangle.A4), "Office");
            request.setPrintMode(mode);
            assertEquals(200, new PrintController(service(job), new PrintJobRegistry()).printJob(request).getStatusCode().value());
            double expectedWidth = mode == PrintMode.STANDARD ? 612 : 216;
            assertEquals(expectedWidth, job.pages.getPageFormat(0).getWidth());
            assertEquals(expectedWidth, job.pages.getPageFormat(1).getWidth());
        }
    }

    @Test
    void invalidInputReturns400AndMissingPrinterReturns404() throws Exception {
        PrintController controller = new PrintController(service(new RecordingPrinterJob()), new PrintJobRegistry());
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
        assertEquals(500, new PrintController(service(job), new PrintJobRegistry()).printJob(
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
                document.addPage(new PDPage(size));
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
                Graphics2D graphics = new BufferedImage(800, 800, BufferedImage.TYPE_INT_RGB).createGraphics();
                try {
                    graphics.translate(3, 5);
                    AffineTransform original = graphics.getTransform();
                    Printable printable = pages.getPrintable(i);
                    // Drivers may invoke the same page callback multiple times.
                    for (int repeat = 0; repeat < 2; repeat++) {
                        assertEquals(Printable.PAGE_EXISTS, printable.print(graphics, pages.getPageFormat(i), i));
                        assertEquals(original, graphics.getTransform());
                    }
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
