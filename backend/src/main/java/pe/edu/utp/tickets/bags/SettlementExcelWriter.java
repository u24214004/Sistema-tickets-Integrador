package pe.edu.utp.tickets.bags;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Component;

/** Monthly settlement as an .xlsx: summary sheet with the bags, and the detail of every hour. */
@Component
public class SettlementExcelWriter {

    private static final ZoneId LIMA = ZoneId.of("America/Lima");
    private static final String[] HEADERS = {
            "Fecha", "Ticket", "Asunto", "Consultor", "Trabajo realizado", "Horas", "Facturable",
            "Bolsa", "Horas de bolsa", "Horas excedentes"
    };

    public byte[] write(SettlementDtos.Settlement s) throws IOException {
        try (var workbook = new XSSFWorkbook(); var output = new ByteArrayOutputStream()) {
            CellStyle header = headerStyle(workbook);
            CellStyle hours = workbook.createCellStyle();
            hours.setDataFormat(workbook.createDataFormat().getFormat("0.00"));
            CellStyle date = workbook.createCellStyle();
            date.setDataFormat(workbook.createDataFormat().getFormat("dd/mm/yyyy"));
            CellStyle bold = workbook.createCellStyle();
            Font boldFont = workbook.createFont();
            boldFont.setBold(true);
            bold.setFont(boldFont);

            summary(workbook.createSheet("Resumen"), s, header, hours, bold);
            detail(workbook.createSheet("Detalle"), s, header, hours, date);

            workbook.getCreationHelper().createFormulaEvaluator().evaluateAll();
            workbook.write(output);
            return output.toByteArray();
        }
    }

    private void summary(Sheet sheet, SettlementDtos.Settlement s, CellStyle header, CellStyle hours, CellStyle bold) {
        int r = 0;
        Row title = sheet.createRow(r++);
        Cell titleCell = title.createCell(0);
        titleCell.setCellValue("Liquidación de horas · " + s.companyName());
        titleCell.setCellStyle(bold);
        r = meta(sheet, r, "RUC", s.companyRuc());
        r = meta(sheet, r, "Periodo", s.from() + " al " + s.to());
        r = meta(sheet, r, "Generado (America/Lima)",
                DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm").withZone(LIMA).format(Instant.now()));
        r++;

        r = headerRow(sheet, r, header, "Concepto", "Horas");
        r = amount(sheet, r, "Horas trabajadas", s.totals().totalMinutes(), hours);
        r = amount(sheet, r, "No facturables", s.totals().nonBillableMinutes(), hours);
        r = amount(sheet, r, "Facturables", s.totals().billableMinutes(), hours);
        r = amount(sheet, r, "  Cargadas a la bolsa", s.totals().bagMinutes(), hours);
        r = amount(sheet, r, "  Excedentes a facturar", s.totals().overflowMinutes(), hours);
        r++;

        r = headerRow(sheet, r, header, "Bolsa", "Compradas", "Usadas", "Saldo", "Excedente", "Vigencia");
        if (s.bags().isEmpty()) {
            sheet.createRow(r++).createCell(0).setCellValue("La empresa no tiene bolsa de horas en este mes");
        }
        for (var bag : s.bags()) {
            Row row = sheet.createRow(r++);
            row.createCell(0).setCellValue(bag.name());
            number(row, 1, bag.purchasedMinutes(), hours);
            number(row, 2, bag.consumedMinutes(), hours);
            number(row, 3, bag.remainingMinutes(), hours);
            number(row, 4, bag.overflowMinutes(), hours);
            row.createCell(5).setCellValue(bag.startsOn() + " al " + bag.endsOn());
        }
        int[] widths = {34, 14, 14, 14, 14, 28};
        for (int i = 0; i < widths.length; i++) {
            sheet.setColumnWidth(i, widths[i] * 256);
        }
    }

    private void detail(Sheet sheet, SettlementDtos.Settlement s, CellStyle header, CellStyle hours, CellStyle date) {
        headerRow(sheet, 0, header, HEADERS);
        int r = 1;
        for (var row : s.rows()) {
            Row line = sheet.createRow(r++);
            Cell day = line.createCell(0);
            day.setCellValue(row.workDate());
            day.setCellStyle(date);
            // Explicit string cells keep user-supplied text from becoming formulas.
            line.createCell(1).setCellValue(row.ticketCode());
            line.createCell(2).setCellValue(row.ticketTitle());
            line.createCell(3).setCellValue(row.consultantName());
            line.createCell(4).setCellValue(row.description());
            number(line, 5, row.minutes(), hours);
            line.createCell(6).setCellValue(row.billable() ? "Sí" : "No");
            line.createCell(7).setCellValue(row.bagName() == null ? "—" : row.bagName());
            number(line, 8, row.bagMinutes(), hours);
            number(line, 9, row.overflowMinutes(), hours);
        }
        if (!s.rows().isEmpty()) {
            Row total = sheet.createRow(r);
            total.createCell(4).setCellValue("TOTAL");
            for (int col : new int[] {5, 8, 9}) {
                String letter = String.valueOf((char) ('A' + col));
                Cell cell = total.createCell(col);
                cell.setCellFormula("SUM(" + letter + "2:" + letter + r + ")");
                cell.setCellStyle(hours);
            }
            sheet.setAutoFilter(new CellRangeAddress(0, r - 1, 0, HEADERS.length - 1));
        }
        int[] widths = {12, 16, 40, 24, 50, 10, 11, 26, 15, 17};
        for (int i = 0; i < widths.length; i++) {
            sheet.setColumnWidth(i, widths[i] * 256);
        }
        sheet.createFreezePane(0, 1);
        sheet.getPrintSetup().setLandscape(true);
    }

    private static int meta(Sheet sheet, int r, String label, String value) {
        Row row = sheet.createRow(r);
        row.createCell(0).setCellValue(label);
        row.createCell(1).setCellValue(value);
        return r + 1;
    }

    private static int amount(Sheet sheet, int r, String label, long minutes, CellStyle hours) {
        Row row = sheet.createRow(r);
        row.createCell(0).setCellValue(label);
        number(row, 1, minutes, hours);
        return r + 1;
    }

    private static void number(Row row, int col, long minutes, CellStyle hours) {
        Cell cell = row.createCell(col);
        cell.setCellValue(minutes / 60.0);
        cell.setCellStyle(hours);
    }

    private static int headerRow(Sheet sheet, int r, CellStyle style, String... labels) {
        Row row = sheet.createRow(r);
        for (int i = 0; i < labels.length; i++) {
            Cell cell = row.createCell(i);
            cell.setCellValue(labels[i]);
            cell.setCellStyle(style);
        }
        return r + 1;
    }

    private static CellStyle headerStyle(XSSFWorkbook workbook) {
        CellStyle style = workbook.createCellStyle();
        Font font = workbook.createFont();
        font.setBold(true);
        font.setColor(IndexedColors.WHITE.getIndex());
        style.setFont(font);
        style.setFillForegroundColor(IndexedColors.DARK_GREEN.getIndex());
        style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        return style;
    }
}
