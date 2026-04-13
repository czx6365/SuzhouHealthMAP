package com.example.healthmap.dto;

import jakarta.validation.constraints.Size;

public record ManualAddressUpdateRequest(
        @Size(max = 512, message = "手工地址长度不能超过 512 个字符。")
        String manualAddress
) {
}
