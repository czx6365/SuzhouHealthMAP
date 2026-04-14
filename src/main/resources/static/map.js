const SPECIAL_HOSPITAL_NAMES = new Set([
    "苏州大学附属第二医院",
    "苏州大学附属第四医院",
    "苏州市立医院山塘院区",
    "苏州市立医院本部",
    "苏州市立医院东区",
    "苏州市立医院太湖分院",
    "苏州市康养医疗集团"
].map(normalizeOrgName));

const FIXED_SPECIAL_HOSPITALS = [
    {
        id: "fixed-suda-second",
        orgCode: "FIXED-001",
        orgName: "苏州大学附属第二医院",
        checkupCount: null,
        resolvedAddress: "三香路1055号",
        longitude: 120.584395,
        latitude: 31.295238,
        isFixedSpecialHospital: true
    },
    {
        id: "fixed-suda-fourth",
        orgCode: "FIXED-002",
        orgName: "苏州大学附属第四医院",
        checkupCount: null,
        resolvedAddress: "崇文路9号",
        longitude: 120.742447,
        latitude: 31.266791,
        isFixedSpecialHospital: true
    },
    {
        id: "fixed-shantang",
        orgCode: "FIXED-003",
        orgName: "苏州市立医院山塘院区",
        checkupCount: null,
        resolvedAddress: "广济路242号",
        longitude: 120.603464,
        latitude: 31.321736,
        isFixedSpecialHospital: true
    },
    {
        id: "fixed-main",
        orgCode: "FIXED-004",
        orgName: "苏州市立医院本部",
        checkupCount: null,
        resolvedAddress: "道前街26号",
        longitude: 120.621205,
        latitude: 31.302023,
        isFixedSpecialHospital: true
    },
    {
        id: "fixed-east",
        orgCode: "FIXED-005",
        orgName: "苏州市立医院东区",
        checkupCount: null,
        resolvedAddress: "白塔西路16号",
        longitude: 120.626775,
        latitude: 31.318828,
        isFixedSpecialHospital: true
    },
    {
        id: "fixed-taihu",
        orgCode: "FIXED-006",
        orgName: "苏州市立医院太湖分院",
        checkupCount: null,
        resolvedAddress: "天鹅荡路80号",
        longitude: 120.577149,
        latitude: 31.190997,
        isFixedSpecialHospital: true
    },
    {
        id: "fixed-kangyang",
        orgCode: "FIXED-007",
        orgName: "苏州市康养医疗集团",
        checkupCount: null,
        resolvedAddress: "金山东路79号苏州龙湖中心F30层",
        longitude: 120.556299,
        latitude: 31.296109,
        isFixedSpecialHospital: true
    }
];

const mapState = {
    map: null,
    infoWindow: null,
    overlays: [],
    points: [],
    baseMapReady: false,
    baseMapWatchdog: null
};

const suzhouCenter = [120.5853, 31.2989];

document.addEventListener("DOMContentLoaded", async () => {
    document.getElementById("applyFilterBtn").addEventListener("click", loadMapPoints);
    document.getElementById("resetFilterBtn").addEventListener("click", () => {
        document.getElementById("minCount").value = "";
        document.getElementById("maxCount").value = "";
        loadMapPoints();
    });

    try {
        const configPayload = await requestJson("/api/public-config");
        const amapJsKey = configPayload.data?.amapJsKey;
        if (!amapJsKey || amapJsKey.includes("replace-with-your") || amapJsKey.includes("请替换")) {
            throw new Error("高德地图 JS Key 未配置，请先在 application.yml 或环境变量中填写。");
        }

        await loadAmapScript(amapJsKey);
        initMap();
        await loadMapPoints();
    } catch (error) {
        setMapStatus(error.message, true);
    }
});

async function loadMapPoints() {
    ensureMapReady();
    setMapStatus("正在加载地图点位...", false);

    try {
        const url = new URL("/api/orgs/map-data", window.location.origin);
        const minCount = document.getElementById("minCount").value.trim();
        const maxCount = document.getElementById("maxCount").value.trim();

        if (minCount) {
            url.searchParams.set("minCount", minCount);
        }
        if (maxCount) {
            url.searchParams.set("maxCount", maxCount);
        }

        const payload = await requestJson(url.toString());
        mapState.points = mergeMapPoints(payload.data || []);
        renderPoints(mapState.points);
    } catch (error) {
        mapState.points = mergeMapPoints([]);
        renderPoints(mapState.points);
        setMapStatus(`固定医院已显示，导入点位加载失败：${error.message}`, true);
    }
}

function initMap() {
    const mapOptions = {
        zoom: 10,
        center: suzhouCenter,
        viewMode: "2D",
        resizeEnable: true,
        features: ["bg", "road", "building", "point"]
    };

    if (typeof AMap.createDefaultLayer === "function") {
        mapOptions.layers = [AMap.createDefaultLayer()];
    }

    mapState.map = new AMap.Map("map", mapOptions);
    mapState.infoWindow = new AMap.InfoWindow({
        offset: new AMap.Pixel(0, -10),
        closeWhenClickMap: true
    });
    mapState.baseMapReady = false;
    bindBaseMapDiagnostics();
    setMapStatus("地图脚本已加载，正在等待底图渲染...", false);
}

function renderPoints(points) {
    clearOverlays();

    if (!points.length) {
        setMapStatus("当前筛选条件下没有可展示的成功编码记录。", false);
        document.getElementById("mapSummary").textContent = "当前展示 0 个点位。";
        mapState.map.setCenter(suzhouCenter);
        mapState.map.setZoom(10);
        return;
    }

    points.forEach((point) => {
        const overlay = isSpecialHospital(point.orgName)
            ? createSpecialHospitalMarker(point)
            : createDefaultCircle(point);

        mapState.overlays.push(overlay);
    });

    const fixedCount = points.filter((point) => point.isFixedSpecialHospital).length;
    const importedCount = Math.max(0, points.length - fixedCount);
    mapState.map.setFitView(mapState.overlays, false, [80, 80, 80, 80]);
    document.getElementById("mapSummary").textContent =
        fixedCount > 0
            ? `当前展示 ${points.length} 个点位，其中 ${fixedCount} 个固定医院为蓝色三角${importedCount > 0 ? `，${importedCount} 个来自导入数据` : ""}。`
            : `当前展示 ${points.length} 个点位。`;
    setMapStatus("地图点位加载完成。", false);
}

function createDefaultCircle(point) {
    const radius = calculateRadius(point.checkupCount || 0);
    const circle = new AMap.CircleMarker({
        center: [Number(point.longitude), Number(point.latitude)],
        radius,
        fillColor: "#d92d20",
        fillOpacity: 0.58,
        strokeColor: "#7a0916",
        strokeWeight: 1.5,
        strokeOpacity: 0.9,
        cursor: "pointer",
        zIndex: 110
    });

    circle.setExtData({
        point,
        baseRadius: radius
    });
    circle.setMap(mapState.map);

    circle.on("mouseover", () => {
        const data = circle.getExtData();
        circle.setOptions({
            radius: data.baseRadius + 3,
            fillOpacity: 0.88,
            strokeWeight: 3
        });
        showInfoWindow(point);
    });

    circle.on("mouseout", () => {
        const data = circle.getExtData();
        circle.setOptions({
            radius: data.baseRadius,
            fillOpacity: 0.58,
            strokeWeight: 1.5
        });
    });

    circle.on("click", () => showInfoWindow(point));
    return circle;
}

function createSpecialHospitalMarker(point) {
    const size = calculateTriangleSize(point.checkupCount || 0);
    const marker = new AMap.Marker({
        position: [Number(point.longitude), Number(point.latitude)],
        offset: new AMap.Pixel(Math.round(size / -2), -size),
        content: createTriangleMarkerHtml(size, false),
        cursor: "pointer",
        zIndex: 140
    });

    marker.setExtData({
        point,
        baseSize: size
    });
    marker.setMap(mapState.map);

    marker.on("mouseover", () => {
        const data = marker.getExtData();
        marker.setContent(createTriangleMarkerHtml(data.baseSize, true));
        showInfoWindow(point);
    });

    marker.on("mouseout", () => {
        const data = marker.getExtData();
        marker.setContent(createTriangleMarkerHtml(data.baseSize, false));
    });

    marker.on("click", () => showInfoWindow(point));
    return marker;
}

function createTriangleMarkerHtml(size, hovered) {
    const stateClass = hovered ? " is-hovered" : "";
    return `
        <div class="custom-map-marker custom-map-marker-triangle${stateClass}" style="--marker-size:${size}px;"></div>
    `;
}

function showInfoWindow(point) {
    const specialTag = isSpecialHospital(point.orgName)
        ? `<p><strong>标记类型：</strong><span class="info-tag">${point.isFixedSpecialHospital ? "固定医院蓝色三角" : "蓝色三角重点医院"}</span></p>`
        : "";
    const content = `
        <div class="info-card">
            <h4>${escapeHtml(point.orgName || "")}</h4>
            ${specialTag}
            <p><strong>体检人数：</strong>${formatCheckupCount(point.checkupCount)}</p>
            <p><strong>解析地址：</strong>${escapeHtml(point.resolvedAddress || "-")}</p>
            <p><strong>坐标：</strong>${Number(point.longitude).toFixed(6)}, ${Number(point.latitude).toFixed(6)}</p>
        </div>
    `;

    mapState.infoWindow.setContent(content);
    mapState.infoWindow.open(mapState.map, [Number(point.longitude), Number(point.latitude)]);
}

function calculateRadius(count) {
    const safeCount = Math.max(0, Number(count || 0));
    return Math.min(24, Math.max(6, 6 + Math.sqrt(safeCount) * 0.45));
}

function calculateTriangleSize(count) {
    return Math.round(calculateRadius(count) * 2 + 8);
}

function clearOverlays() {
    mapState.overlays.forEach((overlay) => overlay.setMap(null));
    mapState.overlays = [];
    if (mapState.infoWindow) {
        mapState.infoWindow.close();
    }
}

function ensureMapReady() {
    if (!mapState.map) {
        throw new Error("地图尚未初始化完成。");
    }
}

function bindBaseMapDiagnostics() {
    clearBaseMapWatchdog();

    const markReady = () => {
        if (mapState.baseMapReady) {
            return;
        }
        mapState.baseMapReady = true;
        clearBaseMapWatchdog();
        setMapStatus("地图底图加载完成。", false);
    };

    mapState.map.on("complete", markReady);
    mapState.map.on("tilesloaded", markReady);

    mapState.baseMapWatchdog = window.setTimeout(() => {
        if (mapState.baseMapReady) {
            return;
        }

        const diagnosticMessage =
            "底图尚未完成加载。通常是高德 JS API Key 未开通 Web端(JS API)、域名白名单不匹配，或网络阻止了瓦片请求。";
        setMapStatus(diagnosticMessage, true);
    }, 8000);
}

function clearBaseMapWatchdog() {
    if (mapState.baseMapWatchdog) {
        window.clearTimeout(mapState.baseMapWatchdog);
        mapState.baseMapWatchdog = null;
    }
}

function setMapStatus(text, isError) {
    const status = document.getElementById("mapStatus");
    status.textContent = text;
    status.className = isError ? "map-status error" : "map-status";
}

function mergeMapPoints(dynamicPoints) {
    const merged = new Map();

    FIXED_SPECIAL_HOSPITALS.forEach((point) => {
        merged.set(normalizeOrgName(point.orgName), { ...point });
    });

    dynamicPoints.forEach((point) => {
        const key = normalizeOrgName(point.orgName);
        if (!merged.has(key)) {
            merged.set(key, point);
            return;
        }

        const fixedPoint = merged.get(key);
        merged.set(key, {
            ...point,
            ...fixedPoint,
            checkupCount: point.checkupCount ?? fixedPoint.checkupCount,
            resolvedAddress: fixedPoint.resolvedAddress || point.resolvedAddress,
            isFixedSpecialHospital: true
        });
    });

    return Array.from(merged.values());
}

function isSpecialHospital(orgName) {
    return SPECIAL_HOSPITAL_NAMES.has(normalizeOrgName(orgName));
}

function normalizeOrgName(value) {
    return String(value || "").replace(/\s+/g, "").trim();
}

function loadAmapScript(key) {
    return new Promise((resolve, reject) => {
        if (window.AMap) {
            resolve();
            return;
        }

        const script = document.createElement("script");
        script.src = `https://webapi.amap.com/maps?v=2.0&key=${encodeURIComponent(key)}`;
        script.async = true;
        script.onload = resolve;
        script.onerror = () => reject(new Error("高德地图 JS API 脚本加载失败。"));
        document.head.appendChild(script);
    });
}

async function requestJson(url, options = {}) {
    const response = await fetch(url, options);
    const payload = await response.json().catch(() => null);

    if (!response.ok || !payload || payload.success === false) {
        const message = payload?.message || `请求失败，状态码：${response.status}。`;
        throw new Error(message);
    }

    return payload;
}

function formatNumber(value) {
    return new Intl.NumberFormat("zh-CN").format(Number(value || 0));
}

function formatCheckupCount(value) {
    if (value === null || value === undefined || value === "") {
        return "-";
    }
    return formatNumber(value);
}

function escapeHtml(value) {
    return String(value)
        .replaceAll("&", "&amp;")
        .replaceAll("<", "&lt;")
        .replaceAll(">", "&gt;")
        .replaceAll('"', "&quot;")
        .replaceAll("'", "&#39;");
}
