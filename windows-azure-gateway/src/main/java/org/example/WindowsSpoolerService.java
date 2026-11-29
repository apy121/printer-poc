package org.example;

import org.springframework.stereotype.Service;

@Service
public class WindowsSpoolerService {
    private final CommandRunner commands;

    public WindowsSpoolerService(CommandRunner commands) {
        this.commands = commands;
    }

    public String getAllPrintJobs() {
        return commands.run("powershell.exe", "-NoProfile", "-NonInteractive", "-Command", """
                $ErrorActionPreference = 'Stop'
                [Console]::OutputEncoding = [System.Text.Encoding]::UTF8
                $allJobs = @(Get-Printer | ForEach-Object {
                    Get-PrintJob -PrinterName $_.Name -ErrorAction Stop
                })
                ConvertTo-Json -InputObject @($allJobs | Select-Object PrinterName, ID, DocumentName, JobStatus, SubmittedTime, TotalPages, PagesPrinted)
                """);
    }
}
