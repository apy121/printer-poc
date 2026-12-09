package org.example;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/print")  // Base path
public class PrintController {

    private final PDFPrintService printService;

    public PrintController(PDFPrintService printService) {
        this.printService = printService;
    }

    @PostMapping("/job")
    public ResponseEntity<String> printJob(@RequestBody PrintRequest request) {
        if (request == null) {
            return ResponseEntity.badRequest().body("request body is required");
        }
        System.out.println("Received request: printerName=" + request.getPrinterName());
        if (request.getFileData() == null || request.getFileData().length == 0) {
            return ResponseEntity.badRequest().body("fileData is required");
        }
        if (request.getPrinterName() == null || request.getPrinterName().isBlank()) {
            return ResponseEntity.badRequest().body("printerName is required");
        }

        try {
            printService.printPDFToPrinter(request.getFileData(), request.getPrinterName(), request.getPrintMode());
            return ResponseEntity.status(200).body("Print job submitted successfully.");
        } catch (PDFPrintService.PrinterNotFoundException e) {
            return ResponseEntity.status(404).body(e.getMessage());
        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(400).body(e.getMessage());
        } catch (RuntimeException e) {
            String errorMessage = e.getCause() != null && e.getCause().getMessage() != null
                    ? e.getCause().getMessage()
                    : e.getMessage();
            return ResponseEntity.status(500).body(errorMessage);
        }
    }

    @GetMapping("/printers")
    public ResponseEntity<?> getAllPrinters() {
        return ResponseEntity.ok(printService.getAllPrinters());
    }

    @GetMapping(value = "/printers/detailed", produces = "application/json")
    public ResponseEntity<?> getDetailedPrinters() {
        return ResponseEntity.ok(printService.getDetailedPrintersInfo());
    }

    // Add a simple health check endpoint
    @GetMapping("/health")
    public String health() {
        return "Application is running!";
    }
}
