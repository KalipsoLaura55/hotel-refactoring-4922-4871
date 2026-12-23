package gr.uoi.cse.hotel.web;

import gr.uoi.cse.hotel.service.*;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.*;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;
import java.time.LocalDate;

@Controller
public class ReportController {

    private final ReportService reportService;

    public ReportController(ReportService reportService) {
        this.reportService = reportService;
    }

    @GetMapping("/reports")
    public String reports() {
        return "reports";

    }

    @GetMapping("/reports/export")
    public ResponseEntity<String> report(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                         @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                         @RequestParam(defaultValue = "false") boolean includeCancelled,
                                         @RequestParam(defaultValue = "true") boolean details, @RequestParam(defaultValue = "TEXT") String format) {
        ReportRequest request = new ReportRequest(from, to, includeCancelled, details, format);
        String data = reportService.managementReport(request);

        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment;filename=hotel-report." + (request.isCsv() ? "csv" : "txt"))
                .contentType(MediaType.TEXT_PLAIN).body(data);

    }

}