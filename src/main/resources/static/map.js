const mapState = {
    map: null,
    infoWindow: null,
    circles: [],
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
        mapState.points = payload.data || [];
        renderPoints(mapState.points);
    } catch (error) {
        clearCircles();
        setMapStatus(error.message, true);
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
    clearCircles();

    if (!points.length) {
        setMapStatus("当前筛选条件下没有可展示的成功编码记录。", false);
        document.getElementById("mapSummary").textContent = "当前展示 0 个点位。";
        mapState.map.setCenter(suzhouCenter);
        mapState.map.setZoom(10);
        return;
    }

    points.forEach((point) => {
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
        mapState.circles.push(circle);
    });

    mapState.map.setFitView(mapState.circles, false, [80, 80, 80, 80]);
    document.getElementById("mapSummary").textContent = `当前展示 ${points.length} 个点位。`;
    setMapStatus("地图点位加载完成。", false);
}

function showInfoWindow(point) {
    const content = `
        <div class="info-card">
            <h4>${escapeHtml(point.orgName || "")}</h4>
            <p><strong>体检人数：</strong>${formatNumber(point.checkupCount || 0)}</p>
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

function clearCircles() {
    mapState.circles.forEach((circle) => circle.setMap(null));
    mapState.circles = [];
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

function escapeHtml(value) {
    return String(value)
        .replaceAll("&", "&amp;")
        .replaceAll("<", "&lt;")
        .replaceAll(">", "&gt;")
        .replaceAll('"', "&quot;")
        .replaceAll("'", "&#39;");
}
