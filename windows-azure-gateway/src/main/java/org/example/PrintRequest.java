package org.example;

public class PrintRequest {
    private byte[] fileData;
    private String printerName;
    private PrintMode printMode = PrintMode.AUTO;

    // Default constructor
    public PrintRequest() {}

    // Constructor
    public PrintRequest(byte[] fileData, String printerName) {
        this.fileData = fileData != null ? fileData.clone() : null;
        this.printerName = printerName;
    }

    public byte[] getFileData() {
        return fileData != null ? fileData.clone() : null;
    }

    public void setFileData(byte[] fileData) {
        this.fileData = fileData != null ? fileData.clone() : null;
    }

    public String getPrinterName() {
        return printerName;
    }

    public void setPrinterName(String printerName) {
        this.printerName = printerName;
    }

    public PrintMode getPrintMode() {
        return printMode;
    }

    public void setPrintMode(PrintMode printMode) {
        this.printMode = printMode == null ? PrintMode.AUTO : printMode;
    }
}

//# Step 1: Convert PDF to Base64
//$filePath = "$env:USERPROFILE\Downloads\test.pdf"
//$base64 = [Convert]::ToBase64String([IO.File]::ReadAllBytes($filePath))
//
//        # Step 2: Prepare JSON body and write to temp file
//$json = @{
//    fileData = $base64
//    printerName = "HP408_POC_CIC_IRP"
//} | ConvertTo-Json -Compress
//
//# Save JSON to a file
//        $tempFile = "$env:TEMP\printjob.json"
//Set-Content -Path $tempFile -Value $json -Encoding UTF8
//
//# Step 3: Send using curl.exe
//curl.exe -X POST http://localhost:9100/api/v1/print/job `
//        -H "Content-Type: application/json" `
//        --data "@$tempFile" `
//        -w "Total response time: %{time_total}s`n"

