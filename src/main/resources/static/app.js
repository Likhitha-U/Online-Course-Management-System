const $ = id => document.getElementById(id);

function showMessage(message, error = false) {
    const el = $("notice") || $("message");
    if (!el) return;

    el.textContent = message;
    el.classList.toggle("error", error);
}

function logout() {
    sessionStorage.clear();
    location.href = "index.html";
}

function requireAuth() {
    if (!sessionStorage.getItem("ocmsAuth")) {
        location.href = "index.html";
        return false;
    }
    return true;
}

async function api(path, options = {}) {
    const headers = { "Content-Type": "application/json" };
    const auth = options.auth === undefined
        ? sessionStorage.getItem("ocmsAuth")
        : options.auth;

    if (auth) headers.Authorization = "Basic " + auth;

    const response = await fetch(path, {
        method: options.method || "GET",
        headers,
        body: options.body === undefined
            ? undefined
            : JSON.stringify(options.body)
    });

    const text = await response.text();
    let data;

    try {
        data = text ? JSON.parse(text) : null;
    } catch {
        data = text;
    }

    if (!response.ok) {
        throw new Error(
            (data && typeof data === "object" &&
                (data.message || data.error)) ||
            `Request failed: ${response.status}`
        );
    }

    return data;
}

function escapeHtml(value) {
    return String(value ?? "").replace(/[&<>"']/g, char => ({
        "&": "&amp;",
        "<": "&lt;",
        ">": "&gt;",
        '"': "&quot;",
        "'": "&#39;"
    })[char]);
}

function asList(data) {
    if (Array.isArray(data)) return data;
    if (data && Array.isArray(data.content)) return data.content;
    return [];
}

async function loadCourses(targetId, isStudent) {
    const target = $(targetId);

    try {
        const path = isStudent
            ? "/api/courses/browse"
            : "/api/courses/my-courses";

        const courses = asList(await api(path));

        if (!courses.length) {
            target.innerHTML = "<p>No courses found.</p>";
            return;
        }

        target.innerHTML = courses.map(c => `
            <article class="course-card">
                <div class="meta">Course ID: ${escapeHtml(c.id)}</div>
                <h3>${escapeHtml(c.title || "Untitled course")}</h3>
                <p>${escapeHtml(c.description || "No description")}</p>
                <p>Category: ${escapeHtml(c.category || "General")}</p>
                ${isStudent
            ? `<button class="btn" onclick="enroll(${Number(c.id)})">Enroll</button>`
            : `<button class="btn secondary"
                        onclick="selectCourse(${Number(c.id)})">
                        Manage content
                    </button>`}
            </article>
        `).join("");
    } catch (err) {
        target.innerHTML =
            `<p class="message error">${escapeHtml(err.message)}</p>`;
    }
}

async function enroll(courseId) {
    try {
        await api(`/api/student/enroll/${courseId}`, { method: "POST" });
        showMessage("Enrollment successful.");
        await loadStudentData();
    } catch (err) {
        showMessage(err.message, true);
    }
}

async function loadStudentData() {
    try {
        const history = asList(await api("/api/student/history"));
        const completed = asList(await api("/api/student/completed-courses"));

        $("enrolledCount").textContent = history.length;
        $("completedCount").textContent = completed.length;

        const average = history.length
            ? Math.round(history.reduce(
                (sum, item) => sum + Number(item.progressPercentage || 0), 0
            ) / history.length)
            : 0;

        $("averageProgress").textContent = average + "%";

        $("history").innerHTML = history.length
            ? history.map(e => {
                const course = e.course || {};
                const title = course.title || e.courseTitle ||
                    (e.courseId ? `Course ${e.courseId}` : "Course details unavailable");
                const courseId = course.id || e.courseId;
                const progress = Math.max(0, Math.min(
                    100, Number(e.progressPercentage || 0)
                ));

                return `
                    <article class="course-card">
                        <div class="meta">Enrollment #${escapeHtml(e.id)}</div>
                        <h3>${escapeHtml(title)}</h3>
                        <p>Status: ${escapeHtml(e.status || "ONGOING")}</p>
                        <p>Enrolled: ${escapeHtml(e.enrollmentDate || "—")}</p>
                        <div class="progress"><span style="width:${progress}%"></span></div>
                        <p>${progress}% complete</p>
                        <div class="actions">
                            ${courseId
                    ? `<button class="btn secondary"
                                    onclick="viewStudentContent(${Number(courseId)}, 'studentContent${Number(e.id)}')">
                                    View content</button>`
                    : ""}
                            <button class="btn"
                                onclick="updateProgress(${Number(e.id)}, ${progress})">
                                Update progress</button>
                        </div>
                        <div id="studentContent${Number(e.id)}"></div>
                    </article>
                `;
            }).join("")
            : "<p>You have not enrolled in any courses yet.</p>";
    } catch (err) {
        $("history").innerHTML =
            `<p class="message error">${escapeHtml(err.message)}</p>`;
    }
}

async function updateProgress(enrollmentId, currentProgress) {
    const answer = prompt("Enter progress from 0 to 100:", currentProgress);
    if (answer === null) return;

    const progress = Number(answer);

    if (!Number.isInteger(progress) || progress < 0 || progress > 100) {
        showMessage("Enter a whole number from 0 to 100.", true);
        return;
    }

    try {
        await api(
            `/api/student/progress/${enrollmentId}?progress=${progress}`,
            { method: "PUT" }
        );
        showMessage("Progress updated.");
        await loadStudentData();
    } catch (err) {
        showMessage(err.message, true);
    }
}

async function viewStudentContent(courseId, targetId) {
    const target = $(targetId);

    try {
        const contents = asList(
            await api(`/api/courses/${courseId}/content`)
        );

        target.innerHTML = contents.length
            ? contents.map(c => `
                <p>
                    <strong>${escapeHtml(c.title || c.type || "Course content")}</strong>
                    ${c.fileUrl || c.url
                ? ` — <a href="${escapeHtml(c.fileUrl || c.url)}"
                             target="_blank" rel="noopener">Open</a>`
                : ""}
                </p>
            `).join("")
            : "<p>No content available.</p>";
    } catch (err) {
        target.innerHTML = `<p class="message error">${escapeHtml(err.message)}</p>`;
    }
}

async function loadProfile() {
    try {
        const history = asList(await api("/api/student/history"));
        const student = history.find(e => e.student)?.student;

        $("profileName").value = student?.name || "";
        $("profileEmail").value =
            student?.email || sessionStorage.getItem("ocmsEmail") || "";
        $("profileContact").value = student?.contact || "";
    } catch (err) {
        $("profileEmail").value = sessionStorage.getItem("ocmsEmail") || "";
    }
}

function selectCourse(id) {
    $("contentCourseId").value = id;
    $("viewCourseId").value = id;
    loadInstructorContent(id);
    $("contentList").scrollIntoView({ behavior: "smooth", block: "start" });
}
async function loadInstructorContent(courseId) {
    try {
        const contents = asList(
            await api(`/api/courses/${courseId}/content`)
        );

        $("contentList").innerHTML = contents.length
            ? contents.map(c => `
                <article class="course-card">
                    <h3>${escapeHtml(c.title || c.type || "Content")}</h3>
                    <p>${escapeHtml(c.type || "")}</p>
                    ${c.fileUrl || c.url
                ? `<a href="${escapeHtml(c.fileUrl || c.url)}"
                             target="_blank" rel="noopener">Open content</a>`
                : ""}
                    
<div class="actions">
    <button class="btn"
        onclick='editContent(${JSON.stringify(c).replace(/'/g, "&#39;")})'>
        Edit content
    </button>

    <button class="btn secondary"
        onclick="deleteContent(${Number(c.id)}, ${Number(courseId)})">
        Delete content
    </button>
</div>

                </article>
            `).join("")
            : "<p>No content available for this course.</p>";
    } catch (err) {
        $("contentList").innerHTML =
            `<p class="message error">${escapeHtml(err.message)}</p>`;
    }
}

async function deleteContent(contentId, courseId) {
    if (!confirm("Delete this content?")) return;

    try {
        await api(`/api/courses/content/${contentId}`, { method: "DELETE" });
        showMessage("Content deleted.");
        await loadInstructorContent(courseId);
    } catch (err) {
        showMessage(err.message, true);
    }
}

async function loadPerformance() {
    try {
        const rows = asList(
            await api("/api/instructor/performance")
        );

        $("performance").innerHTML = rows.length
            ? `<div class="table-wrap">
                <table>
                    <thead>
                        <tr>
                            <th>Student</th>
                            <th>Course</th>
                            <th>Enrollment Date</th>
                            <th>Status</th>
                            <th>Progress</th>
                        </tr>
                    </thead>
                    <tbody>
                        ${rows.map(e => `
                            <tr>
                                <td>${escapeHtml(
                e.student?.name || e.student?.email || "Student"
            )}</td>
                                <td>${escapeHtml(
                e.course?.title || "Course details unavailable"
            )}</td>
                                <td>${escapeHtml(
                e.enrollmentDate
                    ? new Date(e.enrollmentDate).toLocaleDateString()
                    : "—"
            )}</td>
                                <td>${escapeHtml(e.status || "")}</td>
                                <td>${Number(e.progressPercentage || 0)}%</td>
                            </tr>
                        `).join("")}
                    </tbody>
                </table>
            </div>`
            : "<p>No student enrollments yet.</p>";

    } catch (err) {
        $("performance").innerHTML =
            `<p class="message error">${escapeHtml(err.message)}</p>`;
    }
}

function editContent(content) {
    $("editContentId").value = content.id;
    $("editContentTitle").value = content.title || "";
    $("editContentType").value = content.type || "VIDEO";
    $("editContentUrl").value = content.fileUrl || "";

    $("editContentForm").scrollIntoView({
        behavior: "smooth",
        block: "center"
    });
}
