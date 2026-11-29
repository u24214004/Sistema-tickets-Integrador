package pe.edu.utp.tickets.report;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.function.Function;

import com.google.common.collect.ImmutableList;
import com.google.common.collect.ImmutableListMultimap;
import com.google.common.collect.Multimaps;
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
import pe.edu.utp.tickets.ticket.Severity;
import pe.edu.utp.tickets.ticket.TicketDtos;
import pe.edu.utp.tickets.ticket.TicketStatus;

@Component
public class TicketExcelWriter {

    private static final ZoneId LIMA = ZoneId.of("America/Lima");

    private static final String[] HEADERS = {
            "Código",
            "Asunto",
            "Empresa",
            "Solicitante",
            "Severidad",
            "Estado",
            "Fecha de creación (Lima)"
    };

    public byte[] write(
            ImmutableList<TicketDtos.View> tickets,
            TicketStatus status,
            Severity severity,
            String scope
    ) throws IOException {

        var byStatus = Multimaps.index(tickets, TicketDtos.View::status);
        var bySeverity = Multimaps.index(tickets, TicketDtos.View::severity);

        try (var workbook = new XSSFWorkbook(); var output = new ByteArrayOutputStream()) {
            CellStyle header = headerStyle(workbook);
            CellStyle date = workbook.createCellStyle();
            date.setDataFormat(workbook.createDataFormat().getFormat("dd/mm/yyyy hh:mm"));

            writeDetail(workbook, tickets, header, date);

            Sheet summary = workbook.createSheet("Resumen");
            // Each block starts one blank row after the previous one, so adding a status or a
            // severity never makes a table overwrite the next.
            int next = summaryTable(summary, 0, "Estado", TicketStatus.values(), byStatus, ReportLabels::status, header);
            next = summaryTable(summary, next + 2, "Severidad", Severity.values(), bySeverity, ReportLabels::severity,
                    header);

            int meta = next + 2;
            metadata(summary, meta++, "Generado (America/Lima)",
                    DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm").withZone(LIMA).format(Instant.now()));
            metadata(summary, meta++, "Filtro de estado", status == null ? "Todos" : ReportLabels.status(status));
            metadata(summary, meta++, "Filtro de severidad", severity == null ? "Todas" : ReportLabels.severity(severity));
            metadata(summary, meta, "Alcance", scope);

            summary.setColumnWidth(0, 32 * 256);
            summary.setColumnWidth(1, 48 * 256);
            summary.createFreezePane(0, 1);

            workbook.getCreationHelper().createFormulaEvaluator().evaluateAll();
            workbook.write(output);
            return output.toByteArray();
        }
    }

    private void writeDetail(
            XSSFWorkbook workbook,
            ImmutableList<TicketDtos.View> tickets,
            CellStyle header,
            CellStyle date
    ) {
        Sheet sheet = workbook.createSheet("Tickets");
        Row top = sheet.createRow(0);
        int[] widths = {22, 60, 38, 30, 16, 20, 28};

        for (int i = 0; i < HEADERS.length; i++) {
            Cell cell = top.createCell(i);
            cell.setCellValue(HEADERS[i]);
            cell.setCellStyle(header);
            sheet.setColumnWidth(i, widths[i] * 256);
        }

        int index = 1;
        for (var ticket : tickets) {
            Row row = sheet.createRow(index++);
            // Explicit string cells keep user-supplied text from becoming formulas.
            row.createCell(0).setCellValue(ticket.code());
            row.createCell(1).setCellValue(ticket.title());
            row.createCell(2).setCellValue(ticket.companyName());
            row.createCell(3).setCellValue(ticket.requesterName());
            row.createCell(4).setCellValue(ReportLabels.severity(ticket.severity()));
            row.createCell(5).setCellValue(ReportLabels.status(ticket.status()));

            Cell created = row.createCell(6);
            created.setCellValue(LocalDateTime.ofInstant(ticket.createdAt(), LIMA));
            created.setCellStyle(date);
        }

        sheet.createFreezePane(0, 1);
        sheet.setAutoFilter(new CellRangeAddress(0, tickets.size(), 0, HEADERS.length - 1));
        sheet.getPrintSetup().setLandscape(true);
        sheet.setRepeatingRows(new CellRangeAddress(0, 0, -1, -1));
    }

    /** @return index of the table's TOTAL row */
    private <E extends Enum<E>> int summaryTable(
            Sheet sheet,
            int start,
            String title,
            E[] keys,
            ImmutableListMultimap<E, TicketDtos.View> groups,
            Function<E, String> labels,
            CellStyle style
    ) {
        Row header = sheet.createRow(start);

        Cell titleCell = header.createCell(0);
        titleCell.setCellValue(title);
        titleCell.setCellStyle(style);

        Cell countCell = header.createCell(1);
        countCell.setCellValue("Cantidad");
        countCell.setCellStyle(style);

        int index = start + 1;
        for (E key : keys) {
            Row row = sheet.createRow(index++);
            row.createCell(0).setCellValue(labels.apply(key));
            row.createCell(1).setCellValue(groups.get(key).size());
        }

        Row total = sheet.createRow(index);
        total.createCell(0).setCellValue("TOTAL");
        total.createCell(1).setCellFormula("SUM(B" + (start + 2) + ":B" + index + ")");
        return index;
    }

    private void metadata(Sheet sheet, int index, String label, String value) {
        Row row = sheet.createRow(index);
        row.createCell(0).setCellValue(label);
        row.createCell(1).setCellValue(value);
    }

    private CellStyle headerStyle(XSSFWorkbook workbook) {
        Font font = workbook.createFont();
        font.setBold(true);
        font.setColor(IndexedColors.WHITE.getIndex());

        CellStyle style = workbook.createCellStyle();
        style.setFont(font);
        style.setFillForegroundColor(IndexedColors.DARK_GREEN.getIndex());
        style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        return style;
    }
}
