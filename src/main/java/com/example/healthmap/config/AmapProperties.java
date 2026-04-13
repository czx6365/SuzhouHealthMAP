package com.example.healthmap.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "amap")
public class AmapProperties {

    private String webServiceKey;
    private String jsKey;
    private String geocodeUrl;
    private String searchPrefix;
    private String cityName;
    private long requestIntervalMs = 350L;
    private int qpsRetryCount = 2;
    private long qpsRetryBackoffMs = 1_500L;
    private int batchRetryDefaultLimit = 30;

    public String getWebServiceKey() {
        return webServiceKey;
    }

    public void setWebServiceKey(String webServiceKey) {
        this.webServiceKey = webServiceKey;
    }

    public String getJsKey() {
        return jsKey;
    }

    public void setJsKey(String jsKey) {
        this.jsKey = jsKey;
    }

    public String getGeocodeUrl() {
        return geocodeUrl;
    }

    public void setGeocodeUrl(String geocodeUrl) {
        this.geocodeUrl = geocodeUrl;
    }

    public String getSearchPrefix() {
        return searchPrefix;
    }

    public void setSearchPrefix(String searchPrefix) {
        this.searchPrefix = searchPrefix;
    }

    public String getCityName() {
        return cityName;
    }

    public void setCityName(String cityName) {
        this.cityName = cityName;
    }

    public long getRequestIntervalMs() {
        return requestIntervalMs;
    }

    public void setRequestIntervalMs(long requestIntervalMs) {
        this.requestIntervalMs = requestIntervalMs;
    }

    public int getQpsRetryCount() {
        return qpsRetryCount;
    }

    public void setQpsRetryCount(int qpsRetryCount) {
        this.qpsRetryCount = qpsRetryCount;
    }

    public long getQpsRetryBackoffMs() {
        return qpsRetryBackoffMs;
    }

    public void setQpsRetryBackoffMs(long qpsRetryBackoffMs) {
        this.qpsRetryBackoffMs = qpsRetryBackoffMs;
    }

    public int getBatchRetryDefaultLimit() {
        return batchRetryDefaultLimit;
    }

    public void setBatchRetryDefaultLimit(int batchRetryDefaultLimit) {
        this.batchRetryDefaultLimit = batchRetryDefaultLimit;
    }
}
