package org.example;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.JsonMappingException;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.junit.jupiter.api.Test;

import java.awt.print.PageFormat;

import static org.junit.jupiter.api.Assertions.*;

class PrintRequestTest {
    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void omittedModeDefaultsToAutoForExistingRequests() throws Exception {
        PrintRequest request = mapper.readValue(
                "{\"fileData\":\"AQID\",\"printerName\":\"Office\"}", PrintRequest.class);
        assertEquals(PrintMode.AUTO, request.getPrintMode());
        assertArrayEquals(new byte[]{1, 2, 3}, request.getFileData());
        assertEquals(PrintMode.AUTO, new PrintRequest(new byte[]{1}, "Office").getPrintMode());
    }

    @Test
    void explicitNullAlsoDefaultsToAuto() throws Exception {
        assertEquals(PrintMode.AUTO, mapper.readValue(
                "{\"printMode\":null}", PrintRequest.class).getPrintMode());
    }

    @Test
    void explicitModesReachLayoutSelection() throws Exception {
        for (PrintMode mode : PrintMode.values()) {
            PrintRequest request = mapper.readValue(
                    "{\"printMode\":\"" + mode + "\"}", PrintRequest.class);
            assertEquals(mode, request.getPrintMode());
            PdfPrintLayout a4 = PdfPrintLayout.forPage(
                    new PDPage(PDRectangle.A4), new PageFormat(), request.getPrintMode());
            PdfPrintLayout label = PdfPrintLayout.forPage(
                    new PDPage(new PDRectangle(216, 144)), new PageFormat(), request.getPrintMode());
            assertEquals(mode == PrintMode.LABEL_3X2, a4.isLabel());
            assertEquals(mode != PrintMode.STANDARD, label.isLabel());
            assertEquals(mode == PrintMode.LABEL_3X2 ? 203 : 300, a4.getDpi());
            assertEquals(mode == PrintMode.STANDARD ? 300 : 203, label.getDpi());
        }
    }

    @Test
    void invalidModesAreRejectedDuringDeserialization() {
        assertThrows(JsonMappingException.class, () -> mapper.readValue(
                "{\"printMode\":\"INVALID\"}", PrintRequest.class));
    }

    @Test
    void numericModesCannotAccidentallySelectLabelPrinting() {
        for (String value : new String[]{"0", "1", "2", "\"1\"", "true"}) {
            assertThrows(JsonMappingException.class, () -> mapper.readValue(
                    "{\"printMode\":" + value + "}", PrintRequest.class));
        }
    }
}
