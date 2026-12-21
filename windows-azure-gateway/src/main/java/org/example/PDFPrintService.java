package org.example;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.printing.PDFPrintable;
import org.apache.pdfbox.printing.Scaling;
import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Autowired;
import javax.print.PrintService;
import javax.print.PrintServiceLookup;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.awt.print.*;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.io.IOException;
import java.util.function.Supplier;

@Service
public class PDFPrintService {
    private final Supplier<PrinterJob> printerJobs;
    private final Supplier<PrintService[]> printers;

    private final CommandRunner commands;

    @Autowired
    public PDFPrintService(CommandRunner commands) {
        this(PrinterJob::getPrinterJob, () -> PrintServiceLookup.lookupPrintServices(null, null), commands);
    }

    PDFPrintService(Supplier<PrinterJob> printerJobs, Supplier<PrintService[]> printers) {
        this(printerJobs, printers, new CommandRunner());
    }

    private PDFPrintService(Supplier<PrinterJob> printerJobs, Supplier<PrintService[]> printers, CommandRunner commands) {
        this.commands = commands;
        this.printerJobs = printerJobs;
        this.printers = printers;
    }

    static class PrinterNotFoundException extends IllegalArgumentException {
        PrinterNotFoundException(String printerName) {
            super("Printer not found: " + printerName);
        }
    }

    private PDDocument loadDocument(InputStream stream) {
        try {
            return PDDocument.load(stream);
        } catch (IOException e) {
            throw new IllegalArgumentException("Unable to read PDF; send a valid, unencrypted PDF", e);
        }
    }


    public void printPDFToPrinter(byte[] fileData, String printerName) {
        printPDFToPrinter(fileData, printerName, PrintMode.AUTO);
    }

    public void printPDFToPrinter(byte[] fileData, String printerName, PrintMode printMode) {
        long startTime = System.currentTimeMillis();

        System.out.println("==================================================");
        System.out.println("START PDF PRINT");
        System.out.println("==================================================");

        try {
            // ---------------------------------------------------------
            // 1. Basic input validation
            // ---------------------------------------------------------
            if (fileData == null || fileData.length == 0) {
                throw new IllegalArgumentException("PDF fileData is empty");
            }

            if (printerName == null || printerName.trim().isEmpty()) {
                throw new IllegalArgumentException("Printer name is empty");
            }

            System.out.println("Printer requested : " + printerName);
            System.out.println("PDF size          : " + fileData.length + " bytes");

            // ---------------------------------------------------------
            // 2. Load PDF
            // ---------------------------------------------------------
            long pdfLoadStart = System.currentTimeMillis();

            try (InputStream pdfStream = new ByteArrayInputStream(fileData);
                 PDDocument document = loadDocument(pdfStream)) {

                long pdfLoadEnd = System.currentTimeMillis();

                System.out.println(
                        "PDF loaded successfully in "
                                + (pdfLoadEnd - pdfLoadStart)
                                + " ms"
                );

                int numberOfPages = document.getNumberOfPages();

                System.out.println("PDF page count    : " + numberOfPages);
                if (numberOfPages == 0) {
                    throw new IllegalArgumentException("PDF contains no pages");
                }

                // -----------------------------------------------------
                // 3. Log PDF page dimensions
                // -----------------------------------------------------
                for (int i = 0; i < numberOfPages; i++) {

                    PDPage pdfPage = document.getPage(i);

                    float mediaWidth = pdfPage.getMediaBox().getWidth();
                    float mediaHeight = pdfPage.getMediaBox().getHeight();

                    System.out.println(
                            "PDF Page " + (i + 1)
                                    + " dimensions      : "
                                    + mediaWidth
                                    + " x "
                                    + mediaHeight
                                    + " points"
                    );

                    System.out.println(
                            "PDF Page " + (i + 1)
                                    + " dimensions      : "
                                    + (mediaWidth / 72.0)
                                    + " x "
                                    + (mediaHeight / 72.0)
                                    + " inches"
                    );

                    System.out.println(
                            "PDF Page " + (i + 1)
                                    + " dimensions      : "
                                    + (mediaWidth * 25.4 / 72.0)
                                    + " x "
                                    + (mediaHeight * 25.4 / 72.0)
                                    + " mm"
                    );

                    System.out.println(
                            "PDF Page " + (i + 1)
                                    + " rotation         : "
                                    + pdfPage.getRotation()
                    );
                }

                // -----------------------------------------------------
                // 4. Find printer
                // -----------------------------------------------------
                System.out.println("Searching for printers...");

                long printerSearchStart = System.currentTimeMillis();

                PrintService[] services =
                        printers.get();

                long printerSearchEnd = System.currentTimeMillis();

                System.out.println(
                        "Printer lookup took "
                                + (printerSearchEnd - printerSearchStart)
                                + " ms"
                );

                System.out.println(
                        "Number of printers found: "
                                + services.length
                );

                PrintService selectedPrinter = null;

                for (PrintService service : services) {

                    System.out.println(
                            "Available printer      : "
                                    + service.getName()
                    );

                    if (service.getName().equalsIgnoreCase(printerName)) {
                        selectedPrinter = service;
                    }
                }

                if (selectedPrinter == null) {
                    throw new PrinterNotFoundException(printerName);
                }

                System.out.println(
                        "Selected printer       : "
                                + selectedPrinter.getName()
                );

                // -----------------------------------------------------
                // 5. Printer details
                // -----------------------------------------------------
                System.out.println("Printer class          : "
                        + selectedPrinter.getClass().getName());

                System.out.println("Printer description    : "
                        + selectedPrinter);

                // -----------------------------------------------------
                // 6. Create PrinterJob
                // -----------------------------------------------------
                PrinterJob job = printerJobs.get();

                System.out.println(
                        "PrinterJob created     : "
                                + job
                );

                job.setPrintService(selectedPrinter);

                System.out.println(
                        "PrintService assigned successfully"
                );

                // -----------------------------------------------------
                // 7. IMPORTANT:
                //    Inspect driver's DEFAULT PageFormat
                // -----------------------------------------------------
                PageFormat driverDefaultPageFormat =
                        job.defaultPage();

                System.out.println("");
                System.out.println("==================================================");
                System.out.println("PRINTER DEFAULT PAGE FORMAT");
                System.out.println("==================================================");

                logPageFormat(
                        "DRIVER DEFAULT",
                        driverDefaultPageFormat
                );

                // Select independently for each page, including mixed-size PDFs.
                PdfPrintLayout[] layouts = new PdfPrintLayout[numberOfPages];
                for (int i = 0; i < numberOfPages; i++) {
                    layouts[i] = PdfPrintLayout.forPage(document.getPage(i), driverDefaultPageFormat, printMode)
                            .validatedBy(job);
                    System.out.println("PDF Page " + (i + 1) + " print mode: "
                            + (layouts[i].isLabel() ? "LABEL_3X2" : "STANDARD")
                            + (layouts[i].isLabel() ? ", render DPI: " + layouts[i].getDpi()
                            : ", vector printing (rasterization disabled)"));
                    logPageFormat("PAGE " + (i + 1), layouts[i].getPageFormat());
                }

                // -----------------------------------------------------
                // 12. PDF Renderer
                // -----------------------------------------------------
                PDFRenderer renderer =
                        new PDFRenderer(document);

                // -----------------------------------------------------
                // 13. Printable
                // -----------------------------------------------------
                // DPI zero preserves vector printing. Standard pages retain their physical
                // size and page origin instead of being fitted inside driver margins.
                PDFPrintable standardPrintable = new PDFPrintable(
                        document, Scaling.ACTUAL_SIZE, false, 0, false);
                Printable printable =
                        (Graphics g, PageFormat pf, int page) -> {

                            long pageStart =
                                    System.currentTimeMillis();

                            System.out.println("");
                            System.out.println(
                                    "--------------------------------------------------"
                            );

                            System.out.println(
                                    "PRINTABLE CALLBACK"
                            );

                            System.out.println(
                                    "Page requested       : "
                                            + (page + 1)
                            );

                            System.out.println(
                                    "Total pages          : "
                                            + numberOfPages
                            );

                            if (page < 0 || page >= numberOfPages) {

                                System.out.println(
                                        "NO_SUCH_PAGE returned"
                                );

                                return Printable.NO_SUCH_PAGE;
                            }

                            if (!layouts[page].isLabel()) {
                                Graphics2D standardGraphics = (Graphics2D) g.create();
                                try {
                                    // Keep hardware clipping, but do not add its margins to
                                    // the margins already present in the source PDF.
                                    standardGraphics.clip(new java.awt.geom.Rectangle2D.Double(
                                            pf.getImageableX(), pf.getImageableY(),
                                            pf.getImageableWidth(), pf.getImageableHeight()));
                                    PageFormat contentFormat = (PageFormat) pf.clone();
                                    Paper contentPaper = contentFormat.getPaper();
                                    contentPaper.setImageableArea(0, 0,
                                            contentPaper.getWidth(), contentPaper.getHeight());
                                    contentFormat.setPaper(contentPaper);
                                    return standardPrintable.print(standardGraphics, contentFormat, page);
                                } finally {
                                    standardGraphics.dispose();
                                }
                            }

                            Graphics2D drawing = null;
                            try {

                                // -------------------------------------
                                // Use label or standard rendering resolution.
                                // -------------------------------------
                                final int dpi = layouts[page].getDpi();

                                System.out.println(
                                        "Rendering PDF page at : "
                                                + dpi
                                                + " DPI"
                                );

                                long renderStart =
                                        System.currentTimeMillis();

                                BufferedImage image =
                                        renderer.renderImageWithDPI(
                                                page,
                                                dpi
                                        );

                                long renderEnd =
                                        System.currentTimeMillis();

                                System.out.println(
                                        "PDF rendering took    : "
                                                + (renderEnd - renderStart)
                                                + " ms"
                                );

                                System.out.println(
                                        "Rendered image width  : "
                                                + image.getWidth()
                                );

                                System.out.println(
                                        "Rendered image height : "
                                                + image.getHeight()
                                );

                                System.out.println(
                                        "Rendered image type   : "
                                                + image.getType()
                                );

                                // -------------------------------------
                                // PageFormat diagnostics
                                // -------------------------------------
                                System.out.println(
                                        "PageFormat width      : "
                                                + pf.getWidth()
                                );

                                System.out.println(
                                        "PageFormat height     : "
                                                + pf.getHeight()
                                );

                                System.out.println(
                                        "Imageable X           : "
                                                + pf.getImageableX()
                                );

                                System.out.println(
                                        "Imageable Y           : "
                                                + pf.getImageableY()
                                );

                                System.out.println(
                                        "Imageable width       : "
                                                + pf.getImageableWidth()
                                );

                                System.out.println(
                                        "Imageable height      : "
                                                + pf.getImageableHeight()
                                );

                                System.out.println(
                                        "Orientation           : "
                                                + getOrientationName(
                                                pf.getOrientation()
                                        )
                                );

                                // -------------------------------------
                                // Graphics diagnostics
                                // -------------------------------------
                                if (!(g instanceof Graphics2D)) {

                                    throw new IllegalStateException(
                                            "Graphics is not Graphics2D. Actual class: "
                                                    + g.getClass().getName()
                                    );
                                }

                                Graphics2D g2d =
                                        (Graphics2D) g.create();
                                drawing = g2d;

                                // -------------------------------------
                                // Calculate scaling
                                // -------------------------------------
                                double scaleX =
                                        pf.getImageableWidth()
                                                / image.getWidth();

                                double scaleY =
                                        pf.getImageableHeight()
                                                / image.getHeight();

                                double scale =
                                        Math.min(
                                                scaleX,
                                                scaleY
                                        );

                                System.out.println(
                                        "Scale X              : "
                                                + scaleX
                                );

                                System.out.println(
                                        "Scale Y              : "
                                                + scaleY
                                );

                                System.out.println(
                                        "Selected scale       : "
                                                + scale
                                );

                                if (scale <= 0 ||
                                        Double.isNaN(scale) ||
                                        Double.isInfinite(scale)) {

                                    throw new IllegalStateException(
                                            "Invalid scale calculated: "
                                                    + scale
                                    );
                                }

                                // -------------------------------------
                                // Calculate final printed dimensions
                                // -------------------------------------
                                double finalWidth =
                                        image.getWidth()
                                                * scale;

                                double finalHeight =
                                        image.getHeight()
                                                * scale;

                                System.out.println(
                                        "Final printed width  : "
                                                + finalWidth
                                );

                                System.out.println(
                                        "Final printed height : "
                                                + finalHeight
                                );

                                // -------------------------------------
                                // Draw
                                // -------------------------------------
                                g2d.translate(
                                        pf.getImageableX(),
                                        pf.getImageableY()
                                );

                                g2d.scale(
                                        scale,
                                        scale
                                );

                                g2d.drawImage(
                                        image,
                                        0,
                                        0,
                                        null
                                );

                                long pageEnd =
                                        System.currentTimeMillis();

                                System.out.println(
                                        "Page printing callback completed in "
                                                + (pageEnd - pageStart)
                                                + " ms"
                                );

                                return Printable.PAGE_EXISTS;

                            } catch (Exception e) {

                                System.err.println(
                                        "ERROR while rendering page "
                                                + (page + 1)
                                );

                                System.err.println(
                                        "Error type: "
                                                + e.getClass().getName()
                                );

                                System.err.println(
                                        "Error message: "
                                                + e.getMessage()
                                );

                                e.printStackTrace();

                                throw new RuntimeException(
                                        "Failed to render PDF page "
                                                + (page + 1),
                                        e
                                );
                            } finally {
                                if (drawing != null) {
                                    drawing.dispose();
                                }
                            }
                        };

                // Pageable lets each PDF page use its own print layout.
                job.setPageable(new Pageable() {
                    @Override
                    public int getNumberOfPages() {
                        return numberOfPages;
                    }

                    @Override
                    public PageFormat getPageFormat(int pageIndex) {
                        checkPageIndex(pageIndex);
                        return layouts[pageIndex].getPageFormat();
                    }

                    @Override
                    public Printable getPrintable(int pageIndex) {
                        checkPageIndex(pageIndex);
                        return printable;
                    }

                    private void checkPageIndex(int pageIndex) {
                        if (pageIndex < 0 || pageIndex >= numberOfPages) {
                            throw new IndexOutOfBoundsException("Invalid page index: " + pageIndex);
                        }
                    }
                });

                // -----------------------------------------------------
                // 15. Print
                // -----------------------------------------------------
                System.out.println("");
                System.out.println("==================================================");
                System.out.println("STARTING PRINT JOB");
                System.out.println("==================================================");

                long printStart =
                        System.currentTimeMillis();

                job.print();

                long printEnd =
                        System.currentTimeMillis();

                System.out.println("");
                System.out.println(
                        "Print job completed successfully"
                );

                System.out.println(
                        "Printing duration    : "
                                + (printEnd - printStart)
                                + " ms"
                );

                System.out.println(
                        "Total duration       : "
                                + (System.currentTimeMillis()
                                - startTime)
                                + " ms"
                );

                System.out.println(
                        "=================================================="
                );
                System.out.println("END PDF PRINT");
                System.out.println("==================================================");
            }

        } catch (IllegalArgumentException e) {

            System.err.println(
                    "IllegalArgumentException during printing: "
                            + e.getMessage()
            );

            e.printStackTrace();

            throw e;

        } catch (Exception e) {

            System.err.println(
                    "ERROR during PDF printing"
            );

            System.err.println(
                    "Error type    : "
                            + e.getClass().getName()
            );

            System.err.println(
                    "Error message : "
                            + e.getMessage()
            );

            e.printStackTrace();

            throw new RuntimeException(
                    "Failed to print PDF: "
                            + e.getMessage(),
                    e
            );
        }
    }


    /**
     * Logs complete PageFormat/Paper information.
     */
    private void logPageFormat(
            String label,
            PageFormat pageFormat
    ) {
        System.out.println(
                "----- " + label + " -----"
        );

        System.out.println(
                "Width              : "
                        + pageFormat.getWidth()
                        + " points"
        );

        System.out.println(
                "Height             : "
                        + pageFormat.getHeight()
                        + " points"
        );

        System.out.println(
                "Width              : "
                        + (pageFormat.getWidth() / 72.0)
                        + " inches"
        );

        System.out.println(
                "Height             : "
                        + (pageFormat.getHeight() / 72.0)
                        + " inches"
        );

        System.out.println(
                "Imageable X        : "
                        + pageFormat.getImageableX()
        );

        System.out.println(
                "Imageable Y        : "
                        + pageFormat.getImageableY()
        );

        System.out.println(
                "Imageable Width    : "
                        + pageFormat.getImageableWidth()
        );

        System.out.println(
                "Imageable Height   : "
                        + pageFormat.getImageableHeight()
        );

        System.out.println(
                "Imageable Width    : "
                        + (pageFormat.getImageableWidth() / 72.0)
                        + " inches"
        );

        System.out.println(
                "Imageable Height   : "
                        + (pageFormat.getImageableHeight() / 72.0)
                        + " inches"
        );

        System.out.println(
                "Orientation        : "
                        + getOrientationName(
                        pageFormat.getOrientation()
                )
        );

        Paper paper = pageFormat.getPaper();

        System.out.println(
                "Paper Width        : "
                        + paper.getWidth()
                        + " points"
        );

        System.out.println(
                "Paper Height       : "
                        + paper.getHeight()
                        + " points"
        );

        System.out.println(
                "Paper Imageable X  : "
                        + paper.getImageableX()
        );

        System.out.println(
                "Paper Imageable Y  : "
                        + paper.getImageableY()
        );

        System.out.println(
                "Paper Imageable W  : "
                        + paper.getImageableWidth()
        );

        System.out.println(
                "Paper Imageable H  : "
                        + paper.getImageableHeight()
        );
    }


    private String getOrientationName(int orientation) {

        switch (orientation) {

            case PageFormat.PORTRAIT:
                return "PORTRAIT";

            case PageFormat.LANDSCAPE:
                return "LANDSCAPE";

            case PageFormat.REVERSE_LANDSCAPE:
                return "REVERSE_LANDSCAPE";

            default:
                return "UNKNOWN(" + orientation + ")";
        }
    }

    public List<String> getAllPrinters() {
        List<String> printers = new ArrayList<>();
        PrintService[] services = PrintServiceLookup.lookupPrintServices(null, null);
        for (PrintService service : services) {
            printers.add(service.getName());
        }
        return printers;
    }

    public String getDetailedPrintersInfo() {
        return commands.run("powershell.exe", "-NoProfile", "-NonInteractive", "-Command",
                "$ErrorActionPreference = 'Stop'; [Console]::OutputEncoding = [System.Text.Encoding]::UTF8; "
                        + "ConvertTo-Json -InputObject @(Get-Printer | Select-Object "
                        + "Name,ShareName,Location,DriverName,PortName,Comment,PrinterStatus)");
    }
}
