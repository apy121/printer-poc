# printer-poc
java microservice to send print job to local cupserver on the same pc on which microservice is running

## Windows gateway: automatic PDF printing modes

`windows-azure-gateway` keeps both printing behaviors. Send the existing JSON
request to `POST /api/v1/print/job` with Base64 PDF `fileData` and `printerName`;
no new request fields are required.

Optional `printMode` in the JSON body accepts `AUTO`, `LABEL_3X2`, or `STANDARD`.
Omitting it (or sending `null`) defaults to `AUTO`, using the per-page detection
below. `LABEL_3X2` forces the label settings for every page; `STANDARD` forces the
standard settings for every page, with orientation selected from the PDF. Invalid mode values return HTTP 400.
Mode values must be their exact string names; numeric enum indexes are rejected.
Unreadable/password-protected PDFs and blank printer names return HTTP 400. An unknown
printer returns HTTP 404, and print submission failures return HTTP 500.

| PDF page | Printing behavior |
| --- | --- |
| Visible page size 3 × 2 inches | August 18 label behavior: 216 × 144-point paper, zero requested margins, portrait PageFormat, rendered at 203 DPI |
| All other page sizes | Driver default paper size and margins, with portrait/landscape selected from the visible PDF page, printed using PDFPrintable with rasterization disabled (DPI 0) |

Selection is per page, so a mixed-size PDF can use both modes. Detection uses the
CropBox, PDF rotation, and UserUnit, with a one-point dimension tolerance. A
2 × 3-inch page rotated 90° or 270° is recognized as a 3 × 2-inch label. An
unrotated 2 × 3-inch page uses standard mode. Label artwork on an A4 page also
uses standard mode; detection uses the visible page dimensions, not its contents.
Standard pages select orientation after accounting for CropBox and PDF rotation, including
in `STANDARD` mode. Square pages retain the driver default orientation. Paper size and
physical margins remain driver configured; configure A4 paper for A4 documents. The PDF
content is not rotated or rewritten.
Only PDFs are supported by this endpoint.

Standard pages send PDF text and vector graphics through the Java printing pipeline
without first converting the whole page into a bitmap. Embedded images retain their
source quality; final output still depends on the printer driver and hardware. Labels
continue to use the existing 203-DPI bitmap rendering.

Both modes preserve aspect ratio and keep the August 18 diagnostics and error
propagation. The requested page format is validated against the selected driver. Unsupported
3 × 2-inch paper is rejected before submission; driver-reported printable margins
are respected. Successful submission does not confirm physical printing.

Build and run from `windows-azure-gateway` with Java 17:

```sh
mvn clean verify
java -jar target/printer-poc.jar
```

## Windows diagnostics

Print requests return the submission result directly. The gateway does not retain
job history or expose a job-status API. Successful submission means the driver
accepted the job, not that physical printing has completed.

`GET /api/v1/spooler/jobs` and `GET /api/v1/print/printers/detailed` return JSON
arrays, including `[]` when empty. PowerShell commands run without an interactive
profile, have a 30-second timeout and a 1 MiB output limit, and treat PowerShell
errors as failures. Missing/failed commands return HTTP 502, timeouts return HTTP
504, and interrupted commands return HTTP 503. They no longer return error text
with HTTP 200. These diagnostics require Windows with the PrintManagement module.

Hardware verification is still required on the target Windows printer for paper
support, margins, and mixed-size PDF jobs. Automated tests simulate the driver;
they do not send jobs to physical printers.
