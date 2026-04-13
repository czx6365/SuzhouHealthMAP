package com.example.healthmap.controller;

import com.example.healthmap.dto.ApiResponse;
import com.example.healthmap.dto.ImportResultResponse;
import com.example.healthmap.service.ExcelImportService;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/import")
public class ImportController {

    private final ExcelImportService excelImportService;

    public ImportController(ExcelImportService excelImportService) {
        this.excelImportService = excelImportService;
    }

    @PostMapping(value = "/excel", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<ImportResultResponse>> importExcel(@RequestParam("file") MultipartFile file) {
        ImportResultResponse response = excelImportService.importExcel(file);
        return ResponseEntity.ok(ApiResponse.success("Excel 导入完成。", response));
    }
}
