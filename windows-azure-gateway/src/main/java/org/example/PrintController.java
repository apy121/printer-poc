package org.example;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/print")  // Base path
public class PrintController {

    private final PDFPrintService printService;

    private final PrintJobRegistry jobs;

    public PrintController(PDFPrintService printService, PrintJobRegistry jobs) {
        this.printService = printService;
        this.jobs = jobs;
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

        PrintJobRegistry.Job job = jobs.begin(request.getPrinterName(), request.getPrintMode());
        try {
            printService.printPDFToPrinter(request.getFileData(), request.getPrinterName(), request.getPrintMode(), job.jobId());
            jobs.finish(job.jobId(), null);
            return jobResponse(200, job.jobId(), "Print job submitted successfully.");
        } catch (PDFPrintService.PrinterNotFoundException e) {
            jobs.finish(job.jobId(), e.getMessage());
            return jobResponse(404, job.jobId(), e.getMessage());
        } catch (IllegalArgumentException e) {
            jobs.finish(job.jobId(), e.getMessage());
            return jobResponse(400, job.jobId(), e.getMessage());
        } catch (RuntimeException e) {
            String errorMessage = e.getCause() != null && e.getCause().getMessage() != null
                    ? e.getCause().getMessage()
                    : e.getMessage();
            jobs.finish(job.jobId(), errorMessage == null ? "Print submission failed" : errorMessage);
            return jobResponse(500, job.jobId(), errorMessage);
        }
    }

    private ResponseEntity<String> jobResponse(int status, String id, String body) {
        return ResponseEntity.status(status)
                .header("X-Print-Job-Id", id)
                .header("Location", "/api/v1/print/job/status/" + id)
                .body(body);
    }

    @GetMapping("/printers")
    public ResponseEntity<?> getAllPrinters() {
        return ResponseEntity.ok(printService.getAllPrinters());
    }

    @GetMapping(value = "/printers/detailed", produces = "application/json")
    public ResponseEntity<?> getDetailedPrinters() {
        return ResponseEntity.ok(printService.getDetailedPrintersInfo());
    }

    @GetMapping("/job/status/{jobId}")
    public ResponseEntity<?> getPrintJobStatus(@PathVariable String jobId) {
        return ResponseEntity.ok(jobs.get(jobId));
    }

    // Add a simple health check endpoint
    @GetMapping("/health")
    public String health() {
        return "Application is running!";
    }
}
