const manualApi = {
    failed: "/api/orgs/failed",
    getRecord: (id) => `/api/orgs/${id}`,
    updateManualAddress: (id) => `/api/orgs/${id}/manual-address`,
    updateManualAddressAndReGeocode: (id) => `/api/orgs/${id}/manual-address/re-geocode`
};

const manualState = {
    failedRecords: [],
    currentRecord: null,
    selectedId: null
};

document.addEventListener("DOMContentLoaded", async () => {
    const refreshButton = document.getElementById("refreshManualPageBtn");
    const form = document.getElementById("manualAddressForm");
    const saveAndReGeocodeBtn = document.getElementById("saveAndReGeocodeBtn");
    const clearManualAddressBtn = document.getElementById("clearManualAddressBtn");
    const failedRecordList = document.getElementById("failedRecordList");

    refreshButton.addEventListener("click", () => refreshManualPage());

    form.addEventListener("submit", async (event) => {
        event.preventDefault();
        await saveManualAddress();
    });

    saveAndReGeocodeBtn.addEventListener("click", async () => {
        await saveManualAddressAndReGeocode();
    });

    clearManualAddressBtn.addEventListener("click", async () => {
        const confirmed = window.confirm("确定要清空这条记录的手工地址吗？");
        if (!confirmed) {
            return;
        }

        document.getElementById("manualAddress").value = "";
        await saveManualAddress();
    });

    failedRecordList.addEventListener("click", async (event) => {
        const item = event.target.closest(".record-item");
        if (!item) {
            return;
        }

        const id = Number(item.dataset.id);
        if (!id) {
            return;
        }

        await loadRecord(id);
    });

    await refreshManualPage();
});

async function refreshManualPage() {
    try {
        await loadFailedRecords();
        const queryId = Number(new URLSearchParams(window.location.search).get("id"));
        const targetId = queryId || manualState.selectedId || manualState.failedRecords[0]?.id;

        if (targetId) {
            await loadRecord(targetId);
        } else {
            renderEmptyDetail();
        }
    } catch (error) {
        showManualMessage(error.message, "error");
    }
}

async function loadFailedRecords() {
    const list = document.getElementById("failedRecordList");
    list.innerHTML = '<div class="empty-state">正在加载失败记录...</div>';

    const payload = await requestJson(manualApi.failed);
    manualState.failedRecords = payload.data || [];
    renderFailedList();
}

function renderFailedList() {
    const list = document.getElementById("failedRecordList");
    const meta = document.getElementById("failedListMeta");
    const records = manualState.failedRecords;

    meta.textContent = `当前有 ${records.length} 条失败记录可进行手工修正。`;

    if (!records.length) {
        list.innerHTML = '<div class="empty-state">当前没有失败记录，暂时不需要手工修正。</div>';
        return;
    }

    list.innerHTML = records.map((record) => `
        <article class="record-item ${record.id === manualState.selectedId ? "active" : ""}" data-id="${record.id}">
            <div class="record-item-top">
                <strong>${escapeHtml(record.orgName || "-")}</strong>
                <span class="status-badge failed">失败</span>
            </div>
            <p>${escapeHtml(record.orgCode || "-")}</p>
            <p>${formatNumber(record.checkupCount || 0)} 人</p>
            <p class="record-hint">${escapeHtml(record.geocodeMessage || "-")}</p>
        </article>
    `).join("");
}

async function loadRecord(id) {
    manualState.selectedId = id;
    renderFailedList();

    const payload = await requestJson(manualApi.getRecord(id));
    manualState.currentRecord = payload.data;
    renderRecordDetail(payload.data);
    replaceUrlWithSelectedId(id);
}

function renderRecordDetail(record) {
    if (!record) {
        renderEmptyDetail();
        return;
    }

    document.getElementById("manualEmptyState").classList.add("hidden");
    document.getElementById("manualAddressForm").classList.remove("hidden");

    document.getElementById("recordId").value = record.id;
    document.getElementById("detailOrgCode").textContent = record.orgCode || "-";
    document.getElementById("detailOrgName").textContent = record.orgName || "-";
    document.getElementById("detailCheckupCount").textContent = formatNumber(record.checkupCount || 0);
    document.getElementById("detailSourceFile").textContent = record.sourceFileName || "-";
    document.getElementById("detailInputAddress").textContent = record.inputAddress || "-";
    document.getElementById("manualAddress").value = record.manualAddress || "";
    document.getElementById("detailResolvedAddress").textContent = record.resolvedAddress || "-";
    document.getElementById("detailGeocodeMessage").textContent = record.geocodeMessage || "-";
    document.getElementById("detailCoordinates").textContent = formatCoordinates(record.longitude, record.latitude);

    const statusBadge = document.getElementById("detailStatusBadge");
    statusBadge.textContent = record.geocodeStatus || "-";
    statusBadge.className = `status-badge ${String(record.geocodeStatus || "").toLowerCase()}`;
}

function renderEmptyDetail() {
    manualState.currentRecord = null;
    manualState.selectedId = null;
    document.getElementById("manualEmptyState").classList.remove("hidden");
    document.getElementById("manualAddressForm").classList.add("hidden");
    replaceUrlWithSelectedId(null);
    renderFailedList();
}

async function saveManualAddress() {
    const id = Number(document.getElementById("recordId").value);
    if (!id) {
        showManualMessage("请先选择一条记录。", "error");
        return;
    }

    const button = document.getElementById("saveManualAddressBtn");
    setButtonBusy(button, true, "保存中...");

    try {
        const payload = await requestJson(manualApi.updateManualAddress(id), {
            method: "PUT",
            headers: {
                "Content-Type": "application/json"
            },
            body: JSON.stringify({
                manualAddress: document.getElementById("manualAddress").value
            })
        });
        manualState.currentRecord = payload.data;
        renderRecordDetail(payload.data);
        showManualMessage(payload.message, "success");
        await loadFailedRecords();
    } catch (error) {
        showManualMessage(error.message, "error");
    } finally {
        setButtonBusy(button, false, "保存手工地址");
    }
}

async function saveManualAddressAndReGeocode() {
    const id = Number(document.getElementById("recordId").value);
    if (!id) {
        showManualMessage("请先选择一条记录。", "error");
        return;
    }

    const button = document.getElementById("saveAndReGeocodeBtn");
    setButtonBusy(button, true, "编码中...");

    try {
        const payload = await requestJson(manualApi.updateManualAddressAndReGeocode(id), {
            method: "POST",
            headers: {
                "Content-Type": "application/json"
            },
            body: JSON.stringify({
                manualAddress: document.getElementById("manualAddress").value
            })
        });
        manualState.currentRecord = payload.data;
        renderRecordDetail(payload.data);
        showManualMessage(payload.message, "success");
        await loadFailedRecords();
    } catch (error) {
        showManualMessage(error.message, "error");
    } finally {
        setButtonBusy(button, false, "保存并重新编码");
    }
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

function showManualMessage(text, type) {
    const box = document.getElementById("manualMessage");
    box.textContent = text;
    box.className = `message-box ${type}`;
}

function setButtonBusy(button, busy, busyLabel) {
    if (!button) {
        return;
    }
    if (busy) {
        button.dataset.originalLabel = button.textContent;
        button.textContent = busyLabel;
        button.disabled = true;
    } else {
        button.textContent = button.dataset.originalLabel || button.textContent;
        button.disabled = false;
    }
}

function replaceUrlWithSelectedId(id) {
    const url = new URL(window.location.href);
    if (id) {
        url.searchParams.set("id", String(id));
    } else {
        url.searchParams.delete("id");
    }
    window.history.replaceState({}, "", url);
}

function formatNumber(value) {
    return new Intl.NumberFormat("zh-CN").format(Number(value || 0));
}

function formatCoordinates(longitude, latitude) {
    if (longitude == null || latitude == null) {
        return "-";
    }
    return `${Number(longitude).toFixed(6)}, ${Number(latitude).toFixed(6)}`;
}

function escapeHtml(value) {
    return String(value)
        .replaceAll("&", "&amp;")
        .replaceAll("<", "&lt;")
        .replaceAll(">", "&gt;")
        .replaceAll('"', "&quot;")
        .replaceAll("'", "&#39;");
}
