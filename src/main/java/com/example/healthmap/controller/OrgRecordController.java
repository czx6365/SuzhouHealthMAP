package com.example.healthmap.controller;

import com.example.healthmap.dto.ApiResponse;
import com.example.healthmap.dto.BatchReGeocodeResponse;
import com.example.healthmap.dto.MapPointResponse;
import com.example.healthmap.dto.ManualAddressUpdateRequest;
import com.example.healthmap.dto.OrgRecordResponse;
import com.example.healthmap.service.OrgRecordService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/orgs")
public class OrgRecordController {

    private final OrgRecordService orgRecordService;

    public OrgRecordController(OrgRecordService orgRecordService) {
        this.orgRecordService = orgRecordService;
    }

    @GetMapping
    public ResponseEntity<ApiResponse<List<OrgRecordResponse>>> getAllRecords() {
        return ResponseEntity.ok(ApiResponse.success("单位记录查询成功。", orgRecordService.getAllRecords()));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<OrgRecordResponse>> getRecord(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.success("单位记录查询成功。", orgRecordService.getRecord(id)));
    }

    @GetMapping("/map-data")
    public ResponseEntity<ApiResponse<List<MapPointResponse>>> getMapData(
            @RequestParam(required = false) Long minCount,
            @RequestParam(required = false) Long maxCount
    ) {
        return ResponseEntity.ok(ApiResponse.success("地图数据查询成功。", orgRecordService.getMapData(minCount, maxCount)));
    }

    @GetMapping("/failed")
    public ResponseEntity<ApiResponse<List<OrgRecordResponse>>> getFailedRecords() {
        return ResponseEntity.ok(ApiResponse.success("失败记录查询成功。", orgRecordService.getFailedRecords()));
    }

    @PutMapping("/{id}/manual-address")
    public ResponseEntity<ApiResponse<OrgRecordResponse>> updateManualAddress(
            @PathVariable Long id,
            @Valid @RequestBody ManualAddressUpdateRequest request
    ) {
        OrgRecordResponse response = orgRecordService.updateManualAddress(id, request.manualAddress());
        return ResponseEntity.ok(ApiResponse.success("手工地址保存成功。", response));
    }

    @PostMapping("/{id}/re-geocode")
    public ResponseEntity<ApiResponse<OrgRecordResponse>> reGeocode(@PathVariable Long id) {
        OrgRecordResponse response = orgRecordService.reGeocode(id);
        return ResponseEntity.ok(ApiResponse.success("记录重新编码成功。", response));
    }

    @PostMapping("/failed/re-geocode")
    public ResponseEntity<ApiResponse<BatchReGeocodeResponse>> batchReGeocodeFailed(
            @RequestParam(required = false) Integer limit
    ) {
        BatchReGeocodeResponse response = orgRecordService.batchReGeocodeFailed(limit);
        return ResponseEntity.ok(ApiResponse.success(response.message(), response));
    }

    @PostMapping("/{id}/manual-address/re-geocode")
    public ResponseEntity<ApiResponse<OrgRecordResponse>> updateManualAddressAndReGeocode(
            @PathVariable Long id,
            @Valid @RequestBody ManualAddressUpdateRequest request
    ) {
        OrgRecordResponse response = orgRecordService.updateManualAddressAndReGeocode(id, request.manualAddress());
        return ResponseEntity.ok(ApiResponse.success("手工地址已保存，并已重新编码。", response));
    }

    @DeleteMapping("/all")
    public ResponseEntity<ApiResponse<Map<String, Long>>> deleteAll() {
        long deletedCount = orgRecordService.deleteAll();
        return ResponseEntity.ok(ApiResponse.success("全部记录已删除。", Map.of("deletedCount", deletedCount)));
    }
}
