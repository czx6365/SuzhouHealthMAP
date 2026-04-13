package com.example.healthmap.controller;

import com.example.healthmap.config.AmapProperties;
import com.example.healthmap.dto.ApiResponse;
import com.example.healthmap.dto.PublicConfigResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/public-config")
public class PublicConfigController {

    private final AmapProperties amapProperties;

    public PublicConfigController(AmapProperties amapProperties) {
        this.amapProperties = amapProperties;
    }

    @GetMapping
    public ResponseEntity<ApiResponse<PublicConfigResponse>> getPublicConfig() {
        String effectiveJsKey = resolveEffectiveJsKey();
        PublicConfigResponse response = new PublicConfigResponse(
                effectiveJsKey,
                amapProperties.getCityName()
        );
        return ResponseEntity.ok(ApiResponse.success("前端配置查询成功。", response));
    }

    private String resolveEffectiveJsKey() {
        String jsKey = amapProperties.getJsKey();
        if (isConfiguredKey(jsKey)) {
            return jsKey;
        }
        return amapProperties.getWebServiceKey();
    }

    private boolean isConfiguredKey(String key) {
        return key != null
                && !key.isBlank()
                && !key.contains("replace-with-your")
                && !key.contains("请替换");
    }
}
