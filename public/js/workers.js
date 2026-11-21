// ============================================================
// Workers and attendance
// ============================================================

import { requireOwner } from "./auth.js";
import { renderShell, pageHeader } from "./layout.js";
import {
    listWorkers,
    listAttendance,
    createWorker,
    updateWorker,
    setWorkerActive,
    saveAttendance,
    firestoreErrorMessage
} from "./data.js";
import {
    escapeHtml,
    formatDate,
    todayISO,
    statusBadge,
    openModal,
    confirmDialog,
    toast,
    setBusy,
    loadingState,
    emptyState,
    tableEmpty
} from "./ui.js";

const session = await requireOwner();
if (session) {
    const content = renderShell({
        active: "workers",
        title: "Workers",
        subtitle: "Manage your team and record attendance without duplicate entries.",
        actions: `<button class="btn btn-primary" id="add-worker"><i class="fa-solid fa-user-plus"></i> Add worker</button>`
    });

    let workers = [];
    let attendance = [];
    let dateAttendance = [];
    let monthAttendance = [];
    let selectedDate = todayISO();
    let selectedMonth = todayISO().slice(0, 7);
    let search = "";
    let statuses = new Map();

    content.innerHTML = loadingState("Loading workers…");
    initialise();

    async function initialise() {
        try {
            [workers, attendance, dateAttendance, monthAttendance] = await Promise.all([
                listWorkers({ includeInactive: true, max: 500 }),
                listAttendance({ max: 3000 }),
                listAttendance({ date: selectedDate, max: 500 }),
                listAttendance({ month: selectedMonth, max: 2000 })
            ]);
            renderPage();
        } catch (error) {
            console.error(error);
            content.innerHTML = `
                <div class="alert alert-error">
                    <i class="fa-solid fa-circle-exclamation"></i>
                    <div><strong>Workers could not load.</strong><br>${escapeHtml(firestoreErrorMessage(error))}</div>
                </div>
            `;
        }
    }

    function activeWorkers() {
        return workers.filter((worker) => worker.active !== false);
    }

    function recordsForDate(date) {
        return date === selectedDate
            ? dateAttendance
            : attendance.filter((record) => record.date === date);
    }

    function renderPage() {
        const active = activeWorkers();
        const todayRecords = attendance.filter((record) => record.date === todayISO());
        const present = todayRecords.filter((record) => record.status === "Present").length;
        const absent = todayRecords.filter((record) => record.status === "Absent").length;
        const halfDay = todayRecords.filter((record) => record.status === "Half-day").length;

        content.innerHTML = `
            ${pageHeader({
                eyebrow: "Team",
                title: "Workers & attendance",
                description: "Attendance is stored once per worker per date and can be edited safely.",
                actions: `<button class="btn btn-primary" id="add-worker-top"><i class="fa-solid fa-user-plus"></i> Add worker</button>`
            })}

            <section class="kpi-grid">
                ${kpi("Active workers", String(active.length), "fa-users", "teal", "Currently on the team")}
                ${kpi("Present today", String(present), "fa-user-check", "green", formatDate(todayISO()))}
                ${kpi("Absent today", String(absent), "fa-user-xmark", "red", "Marked absent")}
                ${kpi("Half-day today", String(halfDay), "fa-user-clock", "amber", "Marked half-day")}
            </section>

            <div class="grid grid-2">
                <section class="card">
                    <div class="card-header">
                        <div><h2>Team members</h2><p>${escapeHtml(String(workers.length))} worker${workers.length === 1 ? "" : "s"} including inactive</p></div>
                        <button class="btn btn-sm btn-primary" id="add-worker-list"><i class="fa-solid fa-plus"></i> Add</button>
                    </div>
                    <div class="card-body">
                        <div class="search-box mb-16">
                            <i class="fa-solid fa-magnifying-glass"></i>
                            <input type="search" id="worker-search" placeholder="Search by name or phone" value="${escapeHtml(search)}">
                        </div>
                        <div id="worker-table"></div>
                    </div>
                </section>

                <section class="card">
                    <div class="card-header">
                        <div><h2>Mark attendance</h2><p>Select a date and save the team's status</p></div>
                    </div>
                    <div class="card-body">
                        <div class="form-group mb-16">
                            <label for="attendance-date">Attendance date</label>
                            <input type="date" id="attendance-date" value="${escapeHtml(selectedDate)}" max="${todayISO()}">
                        </div>
                        <div id="attendance-list"></div>
                        <button type="button" class="btn btn-primary w-100 mt-16" id="save-attendance">
                            <i class="fa-solid fa-floppy-disk"></i> Save attendance
                        </button>
                        <p class="input-hint mt-8">Saving again updates the same worker/date record, so duplicates cannot be created.</p>
                    </div>
                </section>
            </div>

            <section class="card section-gap">
                <div class="card-header">
                    <div><h2>Monthly attendance summary</h2><p>Loaded from saved attendance records</p></div>
                    <input type="month" id="attendance-month" value="${escapeHtml(selectedMonth)}" style="max-width:180px;">
                </div>
                <div class="card-body card-body-tight" id="monthly-summary"></div>
            </section>

            <section class="card section-gap">
                <div class="card-header">
                    <div><h2>Recent attendance</h2><p>Latest saved attendance records</p></div>
                </div>
                <div class="card-body card-body-tight" id="attendance-history"></div>
            </section>
        `;

        bindPageEvents();
        renderWorkerTable();
        renderAttendance();
        renderMonthlySummary();
        renderAttendanceHistory();
    }

    function bindPageEvents() {
        document.getElementById("add-worker")?.addEventListener("click", () => openWorkerForm());
        document.getElementById("add-worker-top")?.addEventListener("click", () => openWorkerForm());
        document.getElementById("add-worker-list")?.addEventListener("click", () => openWorkerForm());
        document.getElementById("worker-search")?.addEventListener("input", (event) => {
            search = event.target.value.trim();
            renderWorkerTable();
        });
        document.getElementById("attendance-date")?.addEventListener("change", async (event) => {
            const previousDate = selectedDate;
            selectedDate = event.target.value || todayISO();
            const requestedDate = selectedDate;
            try {
                const records = await listAttendance({ date: requestedDate, max: 500 });
                if (requestedDate !== selectedDate) return;
                dateAttendance = records;
                renderAttendance();
            } catch (error) {
                console.error(error);
                if (selectedDate === requestedDate) {
                    selectedDate = previousDate;
                    event.target.value = previousDate;
                    renderAttendance();
                }
                toast(firestoreErrorMessage(error), "error");
            }
        });
        document.getElementById("attendance-month")?.addEventListener("change", async (event) => {
            const previousMonth = selectedMonth;
            selectedMonth = event.target.value || todayISO().slice(0, 7);
            const requestedMonth = selectedMonth;
            try {
                const records = await listAttendance({ month: requestedMonth, max: 2000 });
                if (requestedMonth !== selectedMonth) return;
                monthAttendance = records;
                renderMonthlySummary();
            } catch (error) {
                console.error(error);
                if (selectedMonth === requestedMonth) {
                    selectedMonth = previousMonth;
                    event.target.value = previousMonth;
                    renderMonthlySummary();
                }
                toast(firestoreErrorMessage(error), "error");
            }
        });
        document.getElementById("save-attendance")?.addEventListener("click", saveTeamAttendance);
    }

    function renderWorkerTable() {
        const container = document.getElementById("worker-table");
        if (!container) return;
        const filtered = workers.filter((worker) => {
            if (!search) return true;
            return `${worker.name} ${worker.phone}`.toLowerCase().includes(search.toLowerCase());
        });

        if (filtered.length === 0) {
            container.innerHTML = emptyState("fa-users", "No workers yet", "Add a worker to start recording attendance.", `<button class="btn btn-primary" data-add-worker><i class="fa-solid fa-plus"></i> Add worker</button>`);
            container.querySelector("[data-add-worker]")?.addEventListener("click", () => openWorkerForm());
            return;
        }

        container.innerHTML = `
            <div class="table-wrap">
                <table>
                    <thead><tr><th>Worker</th><th>Phone</th><th>Joining date</th><th>Status</th><th>Actions</th></tr></thead>
                    <tbody>
                        ${filtered.map((worker) => `
                            <tr>
                                <td><div class="table-stack"><strong>${escapeHtml(worker.name)}</strong><span>${escapeHtml(worker.notes || "")}</span></div></td>
                                <td>${escapeHtml(worker.phone || "—")}</td>
                                <td class="nowrap">${worker.joiningDate ? formatDate(worker.joiningDate) : "—"}</td>
                                <td>${statusBadge(worker.active === false ? "Inactive" : "Active")}</td>
                                <td>
                                    <div class="table-actions">
                                        <button class="btn btn-sm btn-secondary" data-edit-worker="${escapeHtml(worker.id)}" title="Edit worker"><i class="fa-solid fa-pen"></i></button>
                                        ${worker.active === false
                                            ? `<button class="btn btn-sm btn-secondary" data-restore-worker="${escapeHtml(worker.id)}" title="Restore worker"><i class="fa-solid fa-rotate-left"></i></button>`
                                            : `<button class="btn btn-sm btn-secondary" data-archive-worker="${escapeHtml(worker.id)}" title="Archive worker"><i class="fa-solid fa-user-slash"></i></button>`}
                                    </div>
                                </td>
                            </tr>
                        `).join("")}
                    </tbody>
                </table>
            </div>
        `;

        container.querySelectorAll("[data-edit-worker]").forEach((button) => {
            button.addEventListener("click", () => {
                const worker = workers.find((item) => item.id === button.dataset.editWorker);
                if (worker) openWorkerForm(worker);
            });
        });
        container.querySelectorAll("[data-archive-worker]").forEach((button) => {
            button.addEventListener("click", () => archiveWorker(button.dataset.archiveWorker));
        });
        container.querySelectorAll("[data-restore-worker]").forEach((button) => {
            button.addEventListener("click", () => restoreWorker(button.dataset.restoreWorker));
        });
    }

    function renderAttendance() {
        const container = document.getElementById("attendance-list");
        if (!container) return;
        const active = activeWorkers();
        const existing = recordsForDate(selectedDate);
        const byWorker = new Map(existing.map((record) => [record.workerId, record]));

        statuses = new Map();
        active.forEach((worker) => {
            const record = byWorker.get(worker.id);
            statuses.set(worker.id, {
                status: record?.status || "Present",
                note: record?.note || ""
            });
        });

        if (active.length === 0) {
            container.innerHTML = emptyState("fa-users", "No active workers", "Add or restore a worker before marking attendance.");
            return;
        }

        container.innerHTML = `
            <div class="attendance-grid">
                ${active.map((worker) => {
                    const entry = statuses.get(worker.id);
                    return `
                        <div class="attendance-row">
                            <strong>${escapeHtml(worker.name)}</strong>
                            <div class="segmented" role="group" aria-label="Attendance for ${escapeHtml(worker.name)}">
                                ${["Present", "Absent", "Half-day"].map((status) => `
                                    <button type="button" data-attendance-worker="${escapeHtml(worker.id)}" data-status="${status}" class="${entry.status === status ? "selected" : ""}">${status}</button>
                                `).join("")}
                            </div>
                        </div>
                    `;
                }).join("")}
            </div>
        `;

        container.querySelectorAll("[data-attendance-worker]").forEach((button) => {
            button.addEventListener("click", () => {
                const workerId = button.dataset.attendanceWorker;
                const entry = statuses.get(workerId);
                if (!entry) return;
                entry.status = button.dataset.status;
                const group = button.closest(".segmented");
                group.querySelectorAll("button").forEach((item) => item.classList.remove("selected"));
                button.classList.add("selected");
            });
        });
    }

    async function saveTeamAttendance() {
        const active = activeWorkers();
        if (active.length === 0) {
            toast("Add an active worker first.", "warning");
            return;
        }
        if (!selectedDate) {
            toast("Choose an attendance date.", "warning");
            return;
        }
        if (selectedDate > todayISO()) {
            toast("Attendance cannot be saved for a future date.", "warning");
            return;
        }

        const button = document.getElementById("save-attendance");
        setBusy(button, true, "Saving…");
        try {
            const entries = active.map((worker) => ({
                workerId: worker.id,
                status: statuses.get(worker.id)?.status || "Present",
                note: statuses.get(worker.id)?.note || ""
            }));
            await saveAttendance(selectedDate, entries);
            [attendance, dateAttendance, monthAttendance] = await Promise.all([
                listAttendance({ max: 3000 }),
                listAttendance({ date: selectedDate, max: 500 }),
                listAttendance({ month: selectedMonth, max: 2000 })
            ]);
            toast(`Attendance saved for ${formatDate(selectedDate)}.`);
            renderPage();
        } catch (error) {
            console.error(error);
            toast(firestoreErrorMessage(error), "error");
            setBusy(button, false);
        }
    }

    function renderMonthlySummary() {
        const container = document.getElementById("monthly-summary");
        if (!container) return;
        const records = monthAttendance.filter((record) => String(record.date || "").startsWith(selectedMonth));
        if (records.length === 0) {
            container.innerHTML = emptyState("fa-calendar-days", "No attendance this month", "Saved attendance for the selected month will appear here.");
            return;
        }

        const byWorker = new Map();
        records.forEach((record) => {
            if (!byWorker.has(record.workerId)) {
                byWorker.set(record.workerId, { present: 0, absent: 0, halfDay: 0 });
            }
            const row = byWorker.get(record.workerId);
            if (record.status === "Present") row.present += 1;
            if (record.status === "Absent") row.absent += 1;
            if (record.status === "Half-day") row.halfDay += 1;
        });

        container.innerHTML = `
            <div class="table-wrap">
                <table>
                    <thead><tr><th>Worker</th><th>Present</th><th>Absent</th><th>Half-day</th><th>Days marked</th></tr></thead>
                    <tbody>
                        ${workers.map((worker) => {
                            const row = byWorker.get(worker.id);
                            if (!row) return "";
                            return `
                                <tr>
                                    <td><strong>${escapeHtml(worker.name)}</strong></td>
                                    <td class="table-number text-success">${row.present}</td>
                                    <td class="table-number text-danger">${row.absent}</td>
                                    <td class="table-number text-warning">${row.halfDay}</td>
                                    <td class="table-number">${row.present + row.absent + row.halfDay}</td>
                                </tr>
                            `;
                        }).join("") || tableEmpty(5, "No worker summary available.")}
                    </tbody>
                </table>
            </div>
        `;
    }

    function renderAttendanceHistory() {
        const container = document.getElementById("attendance-history");
        if (!container) return;
        const recent = attendance.slice(0, 30);
        if (recent.length === 0) {
            container.innerHTML = emptyState("fa-clock-rotate-left", "No attendance recorded", "The latest attendance records will appear here.");
            return;
        }
        const workersById = new Map(workers.map((worker) => [worker.id, worker]));
        container.innerHTML = `
            <div class="table-wrap">
                <table>
                    <thead><tr><th>Date</th><th>Worker</th><th>Status</th><th>Note</th></tr></thead>
                    <tbody>
                        ${recent.map((record) => `
                            <tr>
                                <td class="nowrap">${formatDate(record.date)}</td>
                                <td>${escapeHtml(workersById.get(record.workerId)?.name || "Unknown worker")}</td>
                                <td>${statusBadge(record.status)}</td>
                                <td>${escapeHtml(record.note || "—")}</td>
                            </tr>
                        `).join("")}
                    </tbody>
                </table>
            </div>
        `;
    }

    function openWorkerForm(worker = null) {
        const editing = Boolean(worker);
        const body = document.createElement("form");
        body.id = "worker-form";
        body.innerHTML = `
            <div class="form-grid">
                <div class="form-group span-2">
                    <label for="w-name">Worker name *</label>
                    <input id="w-name" value="${escapeHtml(worker?.name || "")}" required placeholder="Full name">
                </div>
                <div class="form-group">
                    <label for="w-phone">Phone number</label>
                    <input id="w-phone" type="tel" value="${escapeHtml(worker?.phone || "")}" placeholder="Optional">
                </div>
                <div class="form-group">
                    <label for="w-joining">Joining date</label>
                    <input id="w-joining" type="date" value="${escapeHtml(worker?.joiningDate || todayISO())}">
                </div>
                <div class="form-group span-2">
                    <label for="w-notes">Notes</label>
                    <textarea id="w-notes" placeholder="Role or other notes">${escapeHtml(worker?.notes || "")}</textarea>
                </div>
                <div class="form-group span-2">
                    <label class="flex gap-8" style="align-items:center;">
                        <input type="checkbox" id="w-active" ${worker?.active === false ? "" : "checked"}>
                        Active worker
                    </label>
                </div>
            </div>
        `;
        const modal = openModal({
            title: editing ? "Edit worker" : "Add worker",
            body,
            footer: `<button type="button" class="btn btn-secondary" data-close>Cancel</button><button type="button" class="btn btn-primary" data-save>${editing ? "Save changes" : "Add worker"}</button>`,
            size: "md"
        });
        modal.element.querySelector("[data-close]").addEventListener("click", modal.close);
        const saveButton = modal.element.querySelector("[data-save]");
        saveButton.addEventListener("click", async () => {
            const form = modal.element.querySelector("#worker-form");
            if (!form.reportValidity()) return;
            const payload = {
                name: modal.element.querySelector("#w-name").value.trim(),
                phone: modal.element.querySelector("#w-phone").value.trim(),
                joiningDate: modal.element.querySelector("#w-joining").value,
                notes: modal.element.querySelector("#w-notes").value,
                active: modal.element.querySelector("#w-active").checked
            };
            setBusy(saveButton, true, "Saving…");
            try {
                if (editing) {
                    await updateWorker(worker.id, payload);
                    toast("Worker updated.");
                } else {
                    await createWorker(payload);
                    toast("Worker added.");
                }
                modal.close();
                workers = await listWorkers({ includeInactive: true, max: 500 });
                renderPage();
            } catch (error) {
                console.error(error);
                toast(firestoreErrorMessage(error), "error");
                setBusy(saveButton, false);
            }
        });
    }

    async function archiveWorker(workerId) {
        const worker = workers.find((item) => item.id === workerId);
        if (!worker) return;
        const confirmed = await confirmDialog({
            title: "Archive worker?",
            message: `${worker.name} will be marked inactive and removed from daily attendance. Past attendance is kept.`,
            confirmText: "Archive worker",
            danger: true
        });
        if (!confirmed) return;
        try {
            await setWorkerActive(workerId, false);
            workers = await listWorkers({ includeInactive: true, max: 500 });
            toast("Worker archived.");
            renderPage();
        } catch (error) {
            toast(firestoreErrorMessage(error), "error");
        }
    }

    async function restoreWorker(workerId) {
        try {
            await setWorkerActive(workerId, true);
            workers = await listWorkers({ includeInactive: true, max: 500 });
            toast("Worker restored.");
            renderPage();
        } catch (error) {
            toast(firestoreErrorMessage(error), "error");
        }
    }

    function kpi(label, value, icon, tone, note) {
        return `
            <article class="kpi-card kpi-${tone}">
                <div class="kpi-icon"><i class="fa-solid ${icon}"></i></div>
                <div class="kpi-copy"><span>${escapeHtml(label)}</span><strong>${escapeHtml(value)}</strong><small>${escapeHtml(note)}</small></div>
            </article>
        `;
    }
}
