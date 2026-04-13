const apiPaths = {
    upload: "/api/import/excel",
    orgs: "/api/orgs",
    failed: "/api/orgs/failed",
    batchReGeocodeFailed: "/api/orgs/failed/re-geocode",
    deleteAll: "/api/orgs/all"
};

document.addEventListener("DOMContentLoaded", () => {
    const uploadForm = document.getElementById("uploadForm");
    const excelFileInput = document.getElementById("excelFile");
    const uploadMessage = document.getElementById("uploadMessage");
    const latestImportSummary = document.getElementById("latestImportSummary");
    const refreshStatsBtn = document.getElementById("refreshStatsBtn");
    const refreshFailedBtn = document.getElementById("refreshFailedBtn");
    const batchReGeocodeBtn = document.getElementById("batchReGeocodeBtn");
    const deleteAllBtn = document.getElementById("deleteAllBtn");
    const failedRecordsBody = document.getElementById("failedRecordsBody");

    uploadForm.addEventListener("submit", async (event) => {
        event.preventDefault();
        const file = excelFileInput.files[0];
        if (!file) {
            showMessage(uploadMessage, "请先选择一个 Excel 文件。", "error");
            return;
        }

        const formData = new FormData();
        formData.append("file", file);

        setButtonBusy(uploadForm.querySelector("button[type='submit']"), true, "导入中...");
        showMessage(uploadMessage, "正在上传并导入 Excel 文件...", "info");

        try {
            const payload = await requestJson(apiPaths.upload, {
                method: "POST",
                body: formData
            });
            renderLatestImport(payload.data);
            showMessage(uploadMessage, payload.message, "success");
            excelFileInput.value = "";
            await refreshAllPanels();
        } catch (error) {
            showMessage(uploadMessage, error.message, "error");
        } finally {
            setButtonBusy(uploadForm.querySelector("button[type='submit']"), false, "上传并导入");
        }
    });

    refreshStatsBtn.addEventListener("click", refreshCurrentStats);
    refreshFailedBtn.addEventListener("click", loadFailedRecords);
    batchReGeocodeBtn.addEventListener("click", async () => {
        const limit = Number(document.getElementById("failedBatchLimit").value || 30);
        if (!limit || limit < 1) {
            showMessage(uploadMessage, "批量重新编码条数必须大于 0。", "error");
            return;
        }

        setButtonBusy(batchReGeocodeBtn, true, "批量处理中...");
        try {
            const payload = await requestJson(`${apiPaths.batchReGeocodeFailed}?limit=${encodeURIComponent(limit)}`, {
                method: "POST"
            });
            const summary = payload.data;
            showMessage(
                uploadMessage,
                `${payload.message} 本次处理 ${summary.attemptedCount} 条，成功 ${summary.successCount} 条，失败 ${summary.failedCount} 条，跳过 ${summary.skippedCount} 条。`,
                summary.stoppedByQuotaLimit ? "info" : "success"
            );
            await refreshAllPanels();
        } catch (error) {
            showMessage(uploadMessage, error.message, "error");
        } finally {
            setButtonBusy(batchReGeocodeBtn, false, "批量重新编码失败记录");
        }
    });

    deleteAllBtn.addEventListener("click", async () => {
        const confirmed = window.confirm("确定要清空数据库中的全部记录吗？");
        if (!confirmed) {
            return;
        }

        setButtonBusy(deleteAllBtn, true, "清空中...");
        try {
            const payload = await requestJson(apiPaths.deleteAll, {
                method: "DELETE"
            });
            showMessage(uploadMessage, `${payload.message} 共删除 ${payload.data.deletedCount} 条记录。`, "success");
            latestImportSummary.innerHTML = '<div class="empty-state">全部记录已清空。</div>';
            await refreshAllPanels();
        } catch (error) {
            showMessage(uploadMessage, error.message, "error");
        } finally {
            setButtonBusy(deleteAllBtn, false, "清空全部记录");
        }
    });

    failedRecordsBody.addEventListener("click", async (event) => {
        const button = event.target.closest(".re-geocode-btn");
        if (!button) {
            return;
        }

        const id = button.dataset.id;
        setButtonBusy(button, true, "重试中...");
        try {
            const payload = await requestJson(`/api/orgs/${id}/re-geocode`, {
                method: "POST"
            });
            showMessage(uploadMessage, payload.message, "success");
            await refreshAllPanels();
        } catch (error) {
            showMessage(uploadMessage, error.message, "error");
        } finally {
            setButtonBusy(button, false, "重新编码");
        }
    });

    refreshAllPanels().catch((error) => {
        showMessage(uploadMessage, error.message, "error");
    });
});

async function refreshAllPanels() {
    await Promise.all([refreshCurrentStats(), loadFailedRecords()]);
}

async function refreshCurrentStats() {
    const payload = await requestJson(apiPaths.orgs);
    const records = payload.data || [];

    const totals = records.reduce((accumulator, record) => {
        accumulator.totalRows += 1;
        accumulator.totalCheckupCount += Number(record.checkupCount || 0);
        if (record.geocodeStatus === "SUCCESS") {
            accumulator.successCount += 1;
        } else if (record.geocodeStatus === "FAILED") {
            accumulator.failedCount += 1;
        }
        return accumulator;
    }, {
        totalRows: 0,
        successCount: 0,
        failedCount: 0,
        totalCheckupCount: 0
    });

    document.getElementById("statTotalRows").textContent = formatNumber(totals.totalRows);
    document.getElementById("statSuccessCount").textContent = formatNumber(totals.successCount);
    document.getElementById("statFailedCount").textContent = formatNumber(totals.failedCount);
    document.getElementById("statTotalCheckupCount").textContent = formatNumber(totals.totalCheckupCount);
}

async function loadFailedRecords() {
    const failedRecordsBody = document.getElementById("failedRecordsBody");
    failedRecordsBody.innerHTML = '<tr><td colspan="8" class="empty-table">正在加载失败记录...</td></tr>';

    try {
        const payload = await requestJson(apiPaths.failed);
        const records = payload.data || [];

        if (records.length === 0) {
            failedRecordsBody.innerHTML = '<tr><td colspan="8" class="empty-table">暂无失败记录。</td></tr>';
            return;
        }

        failedRecordsBody.innerHTML = records.map((record) => `
            <tr>
                <td>${record.id}</td>
                <td>${escapeHtml(record.orgCode || "")}</td>
                <td>${escapeHtml(record.orgName || "")}</td>
                <td>${formatNumber(record.checkupCount || 0)}</td>
                <td>${escapeHtml(record.manualAddress || "-")}</td>
                <td class="message-cell">${escapeHtml(record.geocodeMessage || "")}</td>
                <td>${escapeHtml(record.sourceFileName || "")}</td>
                <td>
                    <div class="inline-actions">
                        <a class="btn btn-secondary compact-btn" href="/manual.html?id=${record.id}">打开编辑页</a>
                        <button class="btn btn-secondary compact-btn re-geocode-btn" type="button" data-id="${record.id}">重新编码</button>
                    </div>
                </td>
            </tr>
        `).join("");
    } catch (error) {
        failedRecordsBody.innerHTML = `<tr><td colspan="8" class="empty-table error-text">${escapeHtml(error.message)}</td></tr>`;
    }
}

function renderLatestImport(summary) {
    const latestImportSummary = document.getElementById("latestImportSummary");
    if (!summary) {
        latestImportSummary.innerHTML = '<div class="empty-state">暂无导入结果。</div>';
        return;
    }

    latestImportSummary.innerHTML = `
        <div class="summary-grid">
            <div class="summary-item">
                <span class="summary-label">文件名</span>
                <strong>${escapeHtml(summary.fileName || "-")}</strong>
            </div>
            <div class="summary-item">
                <span class="summary-label">工作表名称</span>
                <strong>${escapeHtml(summary.sheetName || "-")}</strong>
            </div>
            <div class="summary-item">
                <span class="summary-label">导入行数</span>
                <strong>${formatNumber(summary.totalRows || 0)}</strong>
            </div>
            <div class="summary-item">
                <span class="summary-label">成功数</span>
                <strong>${formatNumber(summary.successCount || 0)}</strong>
            </div>
            <div class="summary-item">
                <span class="summary-label">失败数</span>
                <strong>${formatNumber(summary.failedCount || 0)}</strong>
            </div>
            <div class="summary-item">
                <span class="summary-label">体检总人数</span>
                <strong>${formatNumber(summary.totalCheckupCount || 0)}</strong>
            </div>
        </div>
    `;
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

function showMessage(container, text, type) {
    container.textContent = text;
    container.className = `message-box ${type}`;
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
