// State
let candidatesCache = [];
let jobsCache = [];
let currentResults = [];
let selectedFiles = [];
let dashboardChartInstance = null;
let comparisonBarChartInstance = null;
let top3RadarChartInstance = null;
let detailModalInstance = null;
let photoCandidateId = null;
let appInitialized = false;
let screeningInProgress = false;
let candidateSearchTerm = '';
let jobSearchTerm = '';
const nativeFetch = window.fetch.bind(window);

window.fetch = async (...args) => {
    const response = await nativeFetch(...args);
    const requestUrl = typeof args[0] === 'string' ? args[0] : args[0]?.url || '';
    if (response.status === 401 && !requestUrl.includes('/api/auth/')) showAuthScreen();
    return response;
};

const SECTION_TITLES = {
    dashboard: 'Dashboard',
    upload: 'Upload Resumes',
    screening: 'Job Description & Screening',
    results: 'Ranked Candidates & Results',
    history: 'Screening History',
    chatbot: 'Candidate Query Assistant'
};

document.addEventListener('DOMContentLoaded', () => {
    setupAuthHandlers();
    checkSession();
});

function setupApp() {
    detailModalInstance = new bootstrap.Modal(document.getElementById('candidateDetailModal'));
    setupNavigation();
    setupUploadHandlers();
    setupScreeningHandlers();
    setupResultsHandlers();
    setupChatHandlers();
    document.querySelectorAll('[data-bs-toggle="tooltip"]').forEach(el => new bootstrap.Tooltip(el));
    loadAllInitialData();
}

function setupAuthHandlers() {
    document.querySelectorAll('.password-toggle').forEach(button => {
        button.addEventListener('click', () => {
            const passwordInput = document.getElementById(button.dataset.passwordTarget);
            const isVisible = passwordInput.type === 'text';
            passwordInput.type = isVisible ? 'password' : 'text';
            button.setAttribute('aria-pressed', String(!isVisible));
            button.setAttribute('aria-label', isVisible ? 'Show password' : 'Hide password');
            button.querySelector('i').className = isVisible ? 'bi bi-eye' : 'bi bi-eye-slash';
        });
    });
    document.getElementById('authModeToggle').addEventListener('click', () => {
        const register = document.getElementById('registerForm');
        const showRegister = register.classList.contains('d-none');
        register.classList.toggle('d-none', !showRegister);
        document.getElementById('loginForm').classList.toggle('d-none', showRegister);
        document.getElementById('authPrompt').textContent = showRegister ? 'Already registered?' : 'New here?';
        document.getElementById('authModeToggle').textContent = showRegister ? 'Sign in' : 'Create an account';
        hideAuthAlert();
    });
    document.getElementById('loginForm').addEventListener('submit', async event => {
        event.preventDefault();
        await submitAuth('/api/auth/login', {
            identifier: document.getElementById('loginIdentifier').value,
            password: document.getElementById('loginPassword').value
        });
    });
    document.getElementById('registerForm').addEventListener('submit', async event => {
        event.preventDefault();
        const account = {
            username: document.getElementById('registerUsername').value,
            email: document.getElementById('registerEmail').value,
            password: document.getElementById('registerPassword').value
        };
        const registered = await submitAuth('/api/auth/register', account, false);
        if (registered) await submitAuth('/api/auth/login', { identifier: account.username, password: account.password });
    });
    document.getElementById('logoutBtn').addEventListener('click', async () => {
        await nativeFetch('/api/auth/logout', { method: 'POST' });
        showAuthScreen();
    });
    document.getElementById('manualPhotoInput').addEventListener('change', uploadManualPhoto);
}

async function checkSession() {
    try {
        const response = await nativeFetch('/api/auth/me');
        if (!response.ok) return showAuthScreen();
        enterApp(await response.json());
    } catch (_) { showAuthScreen(); }
}

async function submitAuth(url, payload, enterAfter = true) {
    const form = document.getElementById(url.endsWith('/login') ? 'loginForm' : 'registerForm');
    const button = form.querySelector('button[type="submit"]');
    const originalLabel = button.textContent.trim();
    button.disabled = true;
    button.innerHTML = '<span class="spinner-border spinner-border-sm me-2" aria-hidden="true"></span>Please wait…';
    try {
        const response = await nativeFetch(url, { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(payload) });
        const data = await response.json().catch(() => ({}));
        if (!response.ok) throw new Error(friendlyApiError(response, data, url.endsWith('/login') ? 'The sign-in details were not recognized. Check your username or email and password.' : 'We could not create your account. Please review the details and try again.'));
        if (enterAfter) enterApp(data);
        else showAuthAlert('success', 'Account created. Signing you in…');
        return true;
    } catch (error) { showAuthAlert('danger', error instanceof TypeError ? 'Unable to connect. Check your connection and try again.' : error.message); return false; }
    finally { button.disabled = false; button.textContent = originalLabel; }
}

function enterApp(user) {
    document.getElementById('authScreen').classList.add('d-none');
    document.getElementById('mainApp').classList.add('authenticated');
    document.getElementById('loggedInName').textContent = user.username || user.name;
    if (!appInitialized) { setupApp(); appInitialized = true; }
    else loadAllInitialData();
}

function showAuthScreen() {
    document.getElementById('mainApp').classList.remove('authenticated');
    document.getElementById('authScreen').classList.remove('d-none');
    candidatesCache = []; jobsCache = []; currentResults = [];
}

function showAuthAlert(type, message) {
    const alert = document.getElementById('authAlert');
    alert.className = `alert alert-${type}`; alert.textContent = message;
}
function hideAuthAlert() { document.getElementById('authAlert').classList.add('d-none'); }

function setupNavigation() {
    document.querySelectorAll('.sidebar-nav .nav-item').forEach(item => {
        item.addEventListener('click', (e) => {
            e.preventDefault();
            const section = item.getAttribute('data-section');
            switchSection(section);
            document.getElementById('sidebar').classList.remove('open');
        });
    });

    document.getElementById('sidebarToggle').addEventListener('click', () => {
        document.getElementById('sidebar').classList.toggle('open');
    });
}

function switchSection(section) {
    document.querySelectorAll('.sidebar-nav .nav-item').forEach(el => {
        el.classList.toggle('active', el.getAttribute('data-section') === section);
    });
    document.querySelectorAll('.app-section').forEach(el => {
        el.classList.toggle('active', el.id === `section-${section}`);
    });
    document.getElementById('pageTitle').textContent = SECTION_TITLES[section] || 'Dashboard';

    if (section === 'dashboard') loadDashboard();
    if (section === 'upload') loadCandidates();
    if (section === 'screening') loadJobs();
    if (section === 'results') loadResultsTab();
    if (section === 'history') loadHistory();
}

async function loadAllInitialData() {
    await Promise.all([loadDashboard(), loadCandidates(), loadJobs(), loadHistory()]);
}

// ---------------- DASHBOARD ----------------
async function loadDashboard() {
    try {
        const res = await fetch('/api/dashboard');
        const data = await res.json();

        document.getElementById('kpiResumes').textContent = data.totalResumesUploaded ?? 0;
        document.getElementById('kpiScreened').textContent = data.totalCandidatesScreened ?? 0;
        document.getElementById('kpiJobs').textContent = data.totalJobDescriptions ?? 0;
        const latest = data.latestTopResults || [];
        document.getElementById('kpiShortlisted').textContent = latest.filter(result => result.overallScore >= 70).length;
        document.getElementById('kpiAverageScore').textContent = latest.length
            ? `${(latest.reduce((sum, result) => sum + result.overallScore, 0) / latest.length).toFixed(1)} / 100`
            : '—';

        const semBadge = document.getElementById('semanticStatusBadge');
        semBadge.innerHTML = `<i class="bi bi-stars me-1 text-primary"></i>${data.semanticEngineStatus ? 'Resume Analysis Ready' : 'Resume Analysis Available'}`;

        renderRecentActivity(data.recentActivity || []);
        renderDashboardChart(latest);
    } catch (err) {
        console.error('Failed to load dashboard:', err);
    }
}

function renderRecentActivity(items) {
    const container = document.getElementById('recentActivityList');
    if (!items.length) {
        container.innerHTML = `<div class="p-4 text-center text-muted">No screening activity recorded yet.</div>`;
        return;
    }
    container.innerHTML = items.map(item => `
        <div class="list-group-item">
            <div class="d-flex justify-content-between align-items-start">
                <div class="fw-semibold small">${escapeHtml(item.jobTitle)}</div>
                <span class="badge bg-primary-subtle text-primary">${item.totalCandidatesScreened} candidates</span>
            </div>
            <div class="small text-muted mt-1">Top match: ${escapeHtml(item.topCandidateName || 'Not available')} · ${Number(item.topScore || 0).toFixed(1)} / 100</div>
            <div class="text-muted" style="font-size: 0.72rem;">${formatDateTime(item.createdAt)}</div>
        </div>
    `).join('');
}

function renderDashboardChart(results) {
    const canvas = document.getElementById('dashboardChart');
    const emptyMsg = document.getElementById('dashboardChartEmpty');
    if (!results.length) {
        canvas.classList.add('d-none');
        emptyMsg.classList.remove('d-none');
        return;
    }
    canvas.classList.remove('d-none');
    emptyMsg.classList.add('d-none');

    if (dashboardChartInstance) dashboardChartInstance.destroy();
    const top = results.slice(0, 8);
    dashboardChartInstance = new Chart(canvas, {
        type: 'bar',
        data: {
            labels: top.map(r => r.candidateName),
            datasets: [{
                label: 'Suitability Score (0–100)',
                data: top.map(r => r.overallScore),
                backgroundColor: '#0F766E',
                borderRadius: 6
            }]
        },
        options: {
            responsive: true,
            maintainAspectRatio: false,
            scales: { y: { beginAtZero: true, max: 100 } }
        }
    });
}

// ---------------- RESUME UPLOAD ----------------
function setupUploadHandlers() {
    const dropZone = document.getElementById('dropZone');
    const input = document.getElementById('resumeFilesInput');
    document.getElementById('candidateSearch').addEventListener('input', event => {
        candidateSearchTerm = event.target.value.trim().toLowerCase();
        renderCandidatesGrid();
    });

    dropZone.addEventListener('dragover', (e) => {
        e.preventDefault();
        dropZone.classList.add('drag-over');
    });
    dropZone.addEventListener('dragleave', () => dropZone.classList.remove('drag-over'));
    dropZone.addEventListener('drop', (e) => {
        e.preventDefault();
        dropZone.classList.remove('drag-over');
        handleSelectedFiles(Array.from(e.dataTransfer.files));
    });
    input.addEventListener('change', (e) => {
        handleSelectedFiles(Array.from(e.target.files));
    });

    document.getElementById('uploadBtn').addEventListener('click', uploadSelectedFiles);
}

function handleSelectedFiles(files) {
    const supported = files.filter(file => /\.(pdf|docx)$/i.test(file.name) && file.size <= 15 * 1024 * 1024);
    const rejected = files.length - supported.length;
    selectedFiles = supported;
    const preview = document.getElementById('selectedFilesPreview');
    if (!selectedFiles.length) {
        preview.classList.add('d-none');
        showUploadAlert('warning', 'Choose PDF or DOCX resume files that are no larger than 15 MB each.');
        return;
    }
    preview.classList.remove('d-none');
    document.getElementById('selectedFilesCount').textContent = `${selectedFiles.length} file(s) ready to upload`;
    document.getElementById('selectedFilesList').textContent = selectedFiles.map(f => f.name).join(', ');
    if (rejected) showUploadAlert('warning', `${rejected} file(s) were skipped. Choose PDF or DOCX files no larger than 15 MB each.`);
    else document.getElementById('uploadStatusAlert').classList.add('d-none');
}

async function uploadSelectedFiles() {
    if (!selectedFiles.length) return;
    const btn = document.getElementById('uploadBtn');
    btn.disabled = true;
    btn.innerHTML = `<span class="spinner-border spinner-border-sm me-1" aria-hidden="true"></span>Uploading…`;
    document.getElementById('uploadProgress').classList.remove('d-none');

    const formData = new FormData();
    selectedFiles.forEach(f => formData.append('files', f));

    try {
        const res = await fetch('/api/candidates/upload', { method: 'POST', body: formData });
        const data = await res.json().catch(() => ({}));
        if (!res.ok) throw new Error(friendlyApiError(res, data, 'We could not upload these resumes. Please check the files and try again.'));

        showUploadAlert('success', `${data.length} resume(s) uploaded and analyzed successfully.`);
        selectedFiles = [];
        document.getElementById('selectedFilesPreview').classList.add('d-none');
        document.getElementById('resumeFilesInput').value = '';
        await loadCandidates();
        await loadDashboard();
    } catch (err) {
        showUploadAlert('danger', err instanceof TypeError ? 'Unable to connect. Check your connection and try uploading again.' : err.message);
    } finally {
        document.getElementById('uploadProgress').classList.add('d-none');
        btn.disabled = false;
        btn.innerHTML = `<i class="bi bi-upload me-1"></i>Upload Resumes`;
    }
}

function showUploadAlert(type, message) {
    const el = document.getElementById('uploadStatusAlert');
    el.className = `alert alert-${type} mt-3 mb-0`;
    el.textContent = message;
    el.classList.remove('d-none');
}

async function loadCandidates() {
    try {
        const res = await fetch('/api/candidates');
        candidatesCache = await res.json();
        renderCandidatesGrid();
    } catch (err) {
        console.error('Failed to load candidates:', err);
    }
}

async function loadHistory() {
    const tbody = document.getElementById('historyTableBody');
    try {
        const response = await fetch('/api/screening/history');
        const history = await response.json().catch(() => []);
        if (!response.ok) throw new Error('Unable to load screening history.');
        if (!history.length) {
            tbody.innerHTML = '<tr><td colspan="6" class="text-center text-muted py-4">No screening runs yet. Analyze a job to see its results here.</td></tr>';
            return;
        }
        tbody.innerHTML = history.map(run => `
            <tr>
                <td>${escapeHtml(run.topCandidateName || 'No candidate ranked')}</td>
                <td>${escapeHtml(run.jobTitle || '')}</td>
                <td><span class="score-pill ${scoreClass(Number(run.topScore || 0))}">${Number(run.topScore || 0).toFixed(1)} / 100</span></td>
                <td>${escapeHtml(formatDateTime(run.createdAt))}</td>
                <td><span class="badge bg-success-subtle text-success-emphasis">Completed</span></td>
                <td>${Number(run.totalCandidatesScreened || 0)}</td>
            </tr>`).join('');
    } catch (_) {
        tbody.innerHTML = '<tr><td colspan="6" class="text-center text-danger py-4">We could not load screening history. Please try again.</td></tr>';
    }
}

function renderCandidatesGrid() {
    const grid = document.getElementById('candidatesGrid');
    document.getElementById('candidateCountBadge').textContent = candidatesCache.length;
    if (!candidatesCache.length) {
        grid.innerHTML = `<div class="col-12"><div class="card border-0 shadow-sm p-4 text-center text-muted">No resumes uploaded yet.</div></div>`;
        return;
    }
    const visibleCandidates = candidatesCache.filter(candidate => {
        const searchable = [candidate.fullName, candidate.originalFileName, ...(candidate.technicalSkills || [])].join(' ').toLowerCase();
        return searchable.includes(candidateSearchTerm);
    });
    if (!visibleCandidates.length) {
        grid.innerHTML = `<div class="col-12"><div class="empty-state"><i class="bi bi-search"></i><div>No candidates match this search.</div></div></div>`;
        return;
    }
    grid.innerHTML = visibleCandidates.map(c => `
        <div class="col-md-6 col-xl-4">
            <div class="card border-0 shadow-sm h-100">
                <div class="card-body d-flex flex-column">
                    <div class="d-flex align-items-center gap-3 mb-3">
                        ${renderAvatar(c.hasPhoto, c.photoUrl, c.fullName)}
                        <div class="min-w-0 flex-1">
                            <h6 class="mb-0 fw-semibold text-truncate">${escapeHtml(c.fullName)}</h6>
                            <div class="small text-muted text-truncate">${escapeHtml(c.originalFileName)} (${escapeHtml(c.fileType)})</div>
                            <span class="badge bg-light text-dark border mt-1">Extracted Resume Info</span>
                        </div>
                    </div>
                    <div class="small mb-2"><strong>Work Experience:</strong> ${c.estimatedExperienceYears} yr(s) estimated</div>
                    <div class="small mb-2"><strong>Education:</strong> <span class="text-muted">${escapeHtml(truncate(c.education, 110))}</span></div>
                    <div class="mb-3">
                        <div class="small fw-semibold mb-1">Relevant Skills:</div>
                        <div>${(c.technicalSkills || []).slice(0, 8).map(s => `<span class="skill-chip skill-chip-neutral">${escapeHtml(s)}</span>`).join('') || '<span class="small text-muted">None detected</span>'}</div>
                    </div>
                    <div class="mt-auto d-flex justify-content-between pt-2 border-top">
                        <div class="d-flex gap-2">
                            <button class="btn btn-sm btn-outline-primary" onclick="openCandidateOnlyModal(${c.id})">View Profile</button>
                            <button class="btn btn-sm btn-outline-secondary" onclick="chooseCandidatePhoto(${c.id})" title="Upload portrait"><i class="bi bi-camera"></i></button>
                        </div>
                        <button class="btn btn-sm btn-outline-danger" onclick="deleteCandidate(${c.id})"><i class="bi bi-trash"></i></button>
                    </div>
                </div>
            </div>
        </div>
    `).join('');
}

async function deleteCandidate(id) {
    if (!confirm('Remove this candidate resume and its screening records?')) return;
    try {
        const response = await fetch(`/api/candidates/${id}`, { method: 'DELETE' });
        if (!response.ok) throw new Error(friendlyApiError(response, await response.json().catch(() => ({})), 'We could not remove this candidate. Please try again.'));
        await loadAllInitialData();
    } catch (error) { alert(error instanceof TypeError ? 'Unable to connect. Check your connection and try again.' : error.message); }
}

function chooseCandidatePhoto(candidateId) {
    photoCandidateId = candidateId;
    const input = document.getElementById('manualPhotoInput');
    input.value = '';
    input.click();
}

async function uploadManualPhoto(event) {
    const file = event.target.files?.[0];
    if (!file || photoCandidateId == null) return;
    const body = new FormData(); body.append('file', file);
    try {
        const response = await fetch(`/api/candidates/${photoCandidateId}/photo`, { method: 'POST', body });
        const data = await response.json().catch(() => ({}));
        if (!response.ok) throw new Error(friendlyApiError(response, data, 'We could not update this photo. Please choose a valid image and try again.'));
        await loadCandidates();
        await loadResultsForSelectedJob();
    } catch (error) { alert(error instanceof TypeError ? 'Unable to connect. Check your connection and try again.' : error.message); }
    finally { photoCandidateId = null; event.target.value = ''; }
}

async function loadResultsForSelectedJob() {
    const select = document.getElementById('resultsJobSelect');
    if (select?.value) await loadResultsForJob(select.value);
}

// ---------------- JOB DESCRIPTION & SCREENING ----------------
function setupScreeningHandlers() {
    document.getElementById('previewSkillsBtn').addEventListener('click', previewJdSkills);
    document.getElementById('jobDescInput').addEventListener('blur', previewJdSkills);
    document.getElementById('saveJobOnlyBtn').addEventListener('click', () => saveJob(false));
    document.getElementById('saveAndScreenBtn').addEventListener('click', () => saveJob(true));
    document.getElementById('jobSearch').addEventListener('input', event => {
        jobSearchTerm = event.target.value.trim().toLowerCase();
        renderSavedJobsList();
    });
}

async function previewJdSkills() {
    const text = `${document.getElementById('jobTitleInput').value} ${document.getElementById('jobDescInput').value}`.trim();
    if (!text) return;
    let res;
    try { res = await fetch('/api/jobs/extract-skills', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ text })
    }); } catch (_) {
        showScreeningFeedback('danger', 'Unable to connect. Check your connection and try again.');
        return;
    }
    const data = await res.json().catch(() => ({}));
    if (!res.ok) {
        showScreeningFeedback('danger', friendlyApiError(res, data, 'We could not prepare the job requirements. Please try again.'));
        return;
    }
    const box = document.getElementById('jdSkillsPreview');
    if (data.skills && data.skills.length) {
        box.innerHTML = data.skills.map(s => `<span class="skill-chip skill-chip-match">${escapeHtml(s)}</span>`).join('');
    } else {
        box.innerHTML = `<span class="text-muted small">No relevant skills identified yet.</span>`;
    }
}

async function saveJob(runImmediately) {
    if (runImmediately && screeningInProgress) return;
    const title = document.getElementById('jobTitleInput').value.trim();
    const descriptionText = document.getElementById('jobDescInput').value.trim();
    if (!title || !descriptionText) {
        showScreeningFeedback('warning', 'Add both a job title and a job description before continuing.');
        return;
    }

    if (runImmediately) setScreeningBusy(true);
    try {
        const res = await fetch('/api/jobs', {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ title, descriptionText })
        });
        const job = await res.json().catch(() => ({}));
        if (!res.ok) throw new Error(friendlyApiError(res, job, 'We could not save this job description. Please try again.'));

        await loadJobs();
        if (runImmediately) {
            await executeScreening(job.id, true);
        } else {
            showScreeningFeedback('success', `Job profile “${job.title}” saved.`);
        }
    } catch (error) {
        showScreeningFeedback('danger', error instanceof TypeError ? 'Unable to connect. Check your connection and try again.' : error.message);
    } finally {
        if (runImmediately) setScreeningBusy(false);
    }
}

function setScreeningBusy(busy) {
    screeningInProgress = busy;
    document.getElementById('screeningProgress').classList.toggle('d-none', !busy);
    document.getElementById('saveAndScreenBtn').disabled = busy;
    document.getElementById('rescreenSelectedJobBtn').disabled = busy;
    document.querySelectorAll('.job-screen-btn').forEach(button => { button.disabled = busy; });
}

function showScreeningFeedback(type, message) {
    const notice = document.getElementById('screeningFeedback');
    notice.className = `alert alert-${type} mt-3 mb-0`;
    notice.textContent = message;
    notice.classList.remove('d-none');
}

async function executeScreening(jobId, lockAlreadyHeld = false) {
    if (!jobId || screeningInProgress && !lockAlreadyHeld) return;
    if (!lockAlreadyHeld) setScreeningBusy(true);
    const completionNotice = document.getElementById('screeningCompleteAlert');
    completionNotice.classList.add('d-none');
    try {
        const res = await fetch('/api/screening/run', {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ jobDescriptionId: jobId })
        });
        const data = await res.json().catch(() => ({}));
        if (!res.ok) throw new Error(friendlyApiError(res, data, 'We could not complete resume analysis. Please try again.'));

        currentResults = data;
        showScreeningFeedback('success', 'Resume analysis completed successfully.');
        await Promise.all([loadDashboard(), loadHistory()]);
        switchSection('results');
        completionNotice.classList.remove('d-none');
        document.getElementById('resultsJobSelect').value = String(jobId);
        renderResults(data, jobId);
    } catch (err) {
        showScreeningFeedback('danger', err instanceof TypeError ? 'Unable to connect. Check your connection and try again.' : err.message);
    } finally {
        if (!lockAlreadyHeld) setScreeningBusy(false);
    }
}

async function loadJobs() {
    try {
        const res = await fetch('/api/jobs');
        jobsCache = await res.json();
        renderSavedJobsList();
        populateJobDropdowns();
    } catch (err) {
        console.error('Failed to load jobs:', err);
    }
}

function renderSavedJobsList() {
    const container = document.getElementById('savedJobsList');
    if (!jobsCache.length) {
        container.innerHTML = `<div class="p-4 text-center text-muted">No job descriptions saved yet.</div>`;
        return;
    }
    const visibleJobs = jobsCache.filter(job => `${job.title} ${job.descriptionText || ''} ${(job.extractedSkills || []).join(' ')}`.toLowerCase().includes(jobSearchTerm));
    if (!visibleJobs.length) {
        container.innerHTML = `<div class="empty-state"><i class="bi bi-search"></i><div>No saved jobs match this search.</div></div>`;
        return;
    }
    container.innerHTML = visibleJobs.map(j => `
        <div class="list-group-item">
            <div class="d-flex justify-content-between align-items-start gap-2">
                <div class="job-list-copy">
                    <div class="fw-semibold">${escapeHtml(j.title)}</div>
                    <div class="small text-muted">${escapeHtml((j.extractedSkills || []).slice(0, 6).join(', ') || 'General')}</div>
                    <div class="small job-description-preview">${escapeHtml(truncate(j.descriptionText, 180))}</div>
                </div>
                <div class="d-flex gap-1">
                    <button class="btn btn-sm btn-primary job-screen-btn" onclick="executeScreening(${j.id})" ${screeningInProgress ? 'disabled' : ''}><i class="bi bi-play-fill me-1"></i>Analyze</button>
                    <button class="btn btn-sm btn-outline-danger" onclick="deleteJob(${j.id})" aria-label="Delete ${escapeHtml(j.title)}"><i class="bi bi-trash"></i></button>
                </div>
            </div>
        </div>
    `).join('');
}

async function deleteJob(id) {
    if (!confirm('Delete this job description and its screening results?')) return;
    try {
        const response = await fetch(`/api/jobs/${id}`, { method: 'DELETE' });
        if (!response.ok) throw new Error(friendlyApiError(response, await response.json().catch(() => ({})), 'We could not delete this job description. Please try again.'));
        await loadAllInitialData();
    } catch (error) { alert(error instanceof TypeError ? 'Unable to connect. Check your connection and try again.' : error.message); }
}

function populateJobDropdowns() {
    const options = jobsCache.length
        ? jobsCache.map(j => `<option value="${j.id}">${escapeHtml(j.title)}</option>`).join('')
        : `<option value="">No saved jobs</option>`;
    document.getElementById('resultsJobSelect').innerHTML = options;
    document.getElementById('chatJobSelect').innerHTML = `<option value="">Latest Screened Job</option>` +
        jobsCache.map(j => `<option value="${j.id}">${escapeHtml(j.title)}</option>`).join('');
}

// ---------------- RESULTS & RANKING ----------------
function setupResultsHandlers() {
    document.getElementById('resultsJobSelect').addEventListener('change', (e) => {
        if (e.target.value) loadResultsForJob(Number(e.target.value));
    });
    document.getElementById('rescreenSelectedJobBtn').addEventListener('click', () => {
        const jobId = Number(document.getElementById('resultsJobSelect').value);
        if (jobId) executeScreening(jobId);
    });
    document.getElementById('exportCsvBtn').addEventListener('click', () => {
        const jobId = document.getElementById('resultsJobSelect').value;
        if (jobId) exportCsv(jobId);
    });
}

async function loadResultsTab() {
    await loadJobs();
    const select = document.getElementById('resultsJobSelect');
    if (select.value) {
        await loadResultsForJob(Number(select.value));
    }
}

async function loadResultsForJob(jobId) {
    try {
        const res = await fetch(`/api/screening/results/${jobId}`);
        const data = await res.json().catch(() => ({}));
        if (!res.ok) throw new Error(friendlyApiError(res, data, 'We could not load results for this job.'));
        currentResults = data;
        renderResults(data, jobId);
    } catch (_) {
        document.getElementById('resultsTableBody').innerHTML = '<tr><td colspan="11" class="text-center text-danger py-4">We could not load these results. Please try again.</td></tr>';
    }
}

function renderResults(results, jobId) {
    const exportBtn = document.getElementById('exportCsvBtn');
    const chartsRow = document.getElementById('resultsChartsRow');
    const cardsRow = document.getElementById('rankedCardsRow');
    const tbody = document.getElementById('resultsTableBody');
    document.getElementById('csvExportFeedback').textContent = '';
    document.getElementById('csvExportFeedback').className = 'small mt-2';

    if (!results || !results.length) {
        exportBtn.disabled = true;
        chartsRow.classList.add('d-none');
        cardsRow.innerHTML = '';
        tbody.innerHTML = `<tr><td colspan="11" class="text-center text-muted py-4">No results for this job yet. Select Analyze to review its candidates.</td></tr>`;
        return;
    }

    exportBtn.disabled = false;
    chartsRow.classList.remove('d-none');
    renderComparisonCharts(results);

    cardsRow.innerHTML = results.slice(0, 6).map(r => `
        <div class="col-md-6 col-xl-4">
            <div class="card border-0 shadow-sm h-100">
                <div class="card-body d-flex flex-column">
                    <div class="d-flex justify-content-between align-items-start mb-3">
                        <div class="d-flex align-items-center gap-2 min-w-0">
                            ${renderAvatar(r.hasPhoto, r.photoUrl, r.candidateName)}
                            <div class="min-w-0">
                                <span class="badge bg-dark mb-1">Rank #${r.rankPosition}</span>
                                <h6 class="mb-0 fw-semibold text-truncate">${escapeHtml(r.candidateName)}</h6>
                            </div>
                        </div>
                        <span class="score-pill ${scoreClass(r.overallScore)}">${r.overallScore.toFixed(1)} / 100</span>
                    </div>
                    <div class="suitability-caption ${scoreClass(r.overallScore)} mb-2">${suitabilityLabel(r.overallScore)}</div>
                    <div class="progress mb-3" style="height: 8px;" role="progressbar" aria-label="Suitability score" aria-valuemin="0" aria-valuemax="100" aria-valuenow="${r.overallScore}">
                        <div class="progress-bar ${progressClass(r.overallScore)}" style="width: ${r.overallScore}%"></div>
                    </div>
                    <div class="small mb-2">
                        <strong>Matching Skills:</strong>
                        ${(r.matchedSkills || []).slice(0, 5).map(s => `<span class="skill-chip skill-chip-match">${escapeHtml(s)}</span>`).join('') || '<span class="text-muted">None</span>'}
                    </div>
                    <div class="small mb-3">
                        <strong>Skills to Improve:</strong>
                        ${(r.missingSkills || []).slice(0, 4).map(s => `<span class="skill-chip skill-chip-miss">${escapeHtml(s)}</span>`).join('') || '<span class="text-success">None identified</span>'}
                    </div>
                    <div class="small text-muted result-summary"><strong>Relevant Project Experience:</strong> ${escapeHtml(truncate(r.projects, 100))}</div>
                    <div class="small text-muted result-summary mb-3"><strong>Work Experience:</strong> ${Number(r.estimatedExperienceYears || 0).toFixed(1)} years estimated · ${escapeHtml(formatDateTime(r.screenedAt))}</div>
                    <div class="mt-auto pt-2 border-top d-flex justify-content-between align-items-center">
                        <small class="text-muted">Rank #${r.rankPosition}</small>
                        <button class="btn btn-sm btn-outline-primary" onclick="openResultDetailModal(${r.candidateId})"><i class="bi bi-person-lines-fill me-1"></i>View Profile</button>
                    </div>
                </div>
            </div>
        </div>
    `).join('');

    tbody.innerHTML = results.map(r => `
        <tr>
            <td><span class="badge bg-dark">#${r.rankPosition}</span></td>
            <td>
                <div class="d-flex align-items-center gap-2">
                    ${renderAvatar(r.hasPhoto, r.photoUrl, r.candidateName, true)}
                    <div>
                        <div class="fw-semibold">${escapeHtml(r.candidateName)}</div>
                        <small class="text-muted">${Number(r.estimatedExperienceYears || 0).toFixed(1)} years estimated</small>
                    </div>
                </div>
            </td>
            <td><span class="score-pill ${scoreClass(r.overallScore)}">${r.overallScore.toFixed(1)} / 100</span><div class="small mt-1">${suitabilityLabel(r.overallScore)}</div></td>
            <td>${r.skillMatchScore.toFixed(1)}</td>
            <td>${r.semanticScore.toFixed(1)}</td>
            <td>${r.tfidfScore.toFixed(1)}</td>
            <td>${r.wekaScore.toFixed(1)}</td>
            <td>${(r.matchedSkills || []).map(s => `<span class="skill-chip skill-chip-match">${escapeHtml(s)}</span>`).join('') || '-'}</td>
            <td>${(r.missingSkills || []).map(s => `<span class="skill-chip skill-chip-miss">${escapeHtml(s)}</span>`).join('') || '<span class="text-success small">None identified</span>'}</td>
            <td>${escapeHtml(formatDateTime(r.screenedAt))}</td>
            <td><button class="btn btn-sm btn-outline-primary" onclick="openResultDetailModal(${r.candidateId})">Profile</button></td>
        </tr>
    `).join('');
}

function renderComparisonCharts(results) {
    const top = results.slice(0, 6);
    if (comparisonBarChartInstance) comparisonBarChartInstance.destroy();
    comparisonBarChartInstance = new Chart(document.getElementById('comparisonBarChart'), {
        type: 'bar',
        data: {
            labels: top.map(r => r.candidateName),
            datasets: [
                { label: 'Suitability Score', data: top.map(r => r.overallScore), backgroundColor: '#0F766E' },
                { label: 'Required Skills Match', data: top.map(r => r.skillMatchScore), backgroundColor: '#1E293B' },
                { label: 'Overall Job Relevance', data: top.map(r => r.semanticScore), backgroundColor: '#0284C7' },
                { label: 'AI Suitability Assessment', data: top.map(r => r.wekaScore), backgroundColor: '#D97706' }
            ]
        },
        options: {
            responsive: true,
            maintainAspectRatio: false,
            scales: { y: { beginAtZero: true, max: 100 } }
        }
    });

    const top3 = results.slice(0, 3);
    const palette = [
        { border: '#0F766E', bg: 'rgba(15, 118, 110, 0.15)' },
        { border: '#1E293B', bg: 'rgba(30, 41, 59, 0.15)' },
        { border: '#D97706', bg: 'rgba(217, 119, 6, 0.15)' }
    ];
    if (top3RadarChartInstance) top3RadarChartInstance.destroy();
    top3RadarChartInstance = new Chart(document.getElementById('top3RadarChart'), {
        type: 'radar',
        data: {
            labels: ['Required Skills', 'Job Relevance', 'Keyword Match', 'Projects', 'Work Experience', 'AI Assessment'],
            datasets: top3.map((r, idx) => ({
                label: `#${r.rankPosition} ${r.candidateName}`,
                data: [r.skillMatchScore, r.semanticScore, r.tfidfScore, r.projectRelevanceScore, r.experienceRelevanceScore, r.wekaScore],
                borderColor: palette[idx].border,
                backgroundColor: palette[idx].bg,
                borderWidth: 2
            }))
        },
        options: {
            responsive: true,
            maintainAspectRatio: false,
            scales: { r: { beginAtZero: true, max: 100 } }
        }
    });
}

// ---------------- MODALS ----------------
function openCandidateOnlyModal(candidateId) {
    const c = candidatesCache.find(x => x.id === candidateId);
    if (!c) return;
    document.getElementById('modalTitle').textContent = `${c.fullName} — Candidate Profile`;
    document.getElementById('modalBody').innerHTML = `
        <div class="d-flex align-items-center gap-3 mb-3">
            ${renderAvatar(c.hasPhoto, c.photoUrl, c.fullName)}
            <div>
                <h5 class="mb-0">${escapeHtml(c.fullName)}</h5>
                <div class="small text-muted">${escapeHtml(c.originalFileName)} &bull; Photo is for display only</div>
            </div>
        </div>
        <h6 class="text-primary fw-semibold mt-3">Candidate Overview</h6>
        <p class="small"><strong>Work Experience:</strong> ${Number(c.estimatedExperienceYears || 0).toFixed(1)} year(s) estimated</p>
        <p class="small"><strong>Relevant Skills:</strong><br>${(c.technicalSkills || []).map(s => `<span class="skill-chip skill-chip-neutral">${escapeHtml(s)}</span>`).join('') || 'None identified'}</p>
        <p class="small"><strong>Education:</strong><br>${escapeHtml(c.education).replace(/\n/g, '<br>')}</p>
        <p class="small"><strong>Relevant Project Experience:</strong><br>${escapeHtml(c.projects).replace(/\n/g, '<br>')}</p>
        <p class="small"><strong>Work Experience:</strong><br>${escapeHtml(c.workExperience).replace(/\n/g, '<br>')}</p>
    `;
    initializeScoreTooltips();
    detailModalInstance.show();
}

function openResultDetailModal(candidateId) {
    const r = currentResults.find(x => x.candidateId === candidateId);
    if (!r) return;
    document.getElementById('modalTitle').textContent = `#${r.rankPosition} ${r.candidateName} — Candidate Review`;
    document.getElementById('modalBody').innerHTML = `
        <div class="d-flex justify-content-between align-items-center mb-3 p-3 bg-light rounded">
            <div class="d-flex align-items-center gap-3">
                ${renderAvatar(r.hasPhoto, r.photoUrl, r.candidateName)}
                <div>
                    <h5 class="mb-0">${escapeHtml(r.candidateName)}</h5>
                    <div class="small text-muted">Job: ${escapeHtml(r.jobTitle)}</div>
                </div>
            </div>
            <div class="text-end">
                <div class="small text-muted">Suitability Score</div>
                <span class="score-pill ${scoreClass(r.overallScore)} fs-6">${r.overallScore.toFixed(1)} / 100</span>
                <div class="small mt-1">${suitabilityLabel(r.overallScore)}</div>
            </div>
        </div>
        <div class="small text-muted mb-3">Screened ${escapeHtml(formatDateTime(r.screenedAt))} · Decision-support indicator only</div>

        <div class="mb-3">
            <h6 class="text-primary fw-semibold"><i class="bi bi-clipboard-data me-1"></i>Suitability Score Breakdown</h6>
            <div class="row g-2 small mb-2">
                <div class="col-12 col-sm-6 col-lg-4"><div class="p-2 border rounded">Required Skills Match (30%) ${scoreTooltip('Compares extracted candidate skills with requirements found in the job description.')}<strong>${r.skillMatchScore.toFixed(1)}</strong></div></div>
                <div class="col-12 col-sm-6 col-lg-4"><div class="p-2 border rounded">Overall Job Relevance (22%) ${scoreTooltip('Measures how relevant the resume content is to this job.')}<strong>${r.semanticScore.toFixed(1)}</strong></div></div>
                <div class="col-12 col-sm-6 col-lg-4"><div class="p-2 border rounded">Relevant Project Experience (15%) ${scoreTooltip('Compares project details with the role and its required skills.')}<strong>${r.projectRelevanceScore.toFixed(1)}</strong></div></div>
                <div class="col-12 col-sm-6 col-lg-4"><div class="p-2 border rounded">Keyword Match (13%) ${scoreTooltip('Compares job-related terms found in the resume and job description.')}<strong>${r.tfidfScore.toFixed(1)}</strong></div></div>
                <div class="col-12 col-sm-6 col-lg-4"><div class="p-2 border rounded">Work Experience Match (10%) ${scoreTooltip('Combines work-section relevance and alignment with the requested years of experience.')}<strong>${r.experienceRelevanceScore.toFixed(1)}</strong></div></div>
                <div class="col-12 col-sm-6 col-lg-4"><div class="p-2 border rounded">AI Suitability Assessment (10%) ${scoreTooltip('Additional assessment from the existing machine-learning component.')}<strong>${r.wekaScore.toFixed(1)}</strong></div></div>
            </div>
            <div class="p-2 bg-light rounded border small mb-2">
                These weighted components add up to the displayed suitability score. Use the breakdown alongside the candidate's experience and project details during review.
            </div>
            <div class="small mb-1"><strong>Matching Skills:</strong> ${(r.matchedSkills || []).map(s => `<span class="skill-chip skill-chip-match">${escapeHtml(s)}</span>`).join('') || 'None identified'}</div>
            <div class="small"><strong>Skills to Improve:</strong> ${(r.missingSkills || []).map(s => `<span class="skill-chip skill-chip-miss">${escapeHtml(s)}</span>`).join('') || '<span class="text-success">None identified</span>'}</div>
        </div>

        <hr>
        <h6 class="text-secondary fw-semibold"><i class="bi bi-file-earmark-text me-1"></i>Resume Details</h6>
        <p class="small"><strong>Education:</strong><br>${escapeHtml(r.education).replace(/\n/g, '<br>')}</p>
        <p class="small"><strong>Relevant Project Experience:</strong><br>${escapeHtml(r.projects).replace(/\n/g, '<br>')}</p>
        <p class="small"><strong>Work Experience:</strong><br>${escapeHtml(r.workExperience).replace(/\n/g, '<br>')}</p>
    `;
    initializeScoreTooltips();
    detailModalInstance.show();
}

// ---------------- CANDIDATE QUERY ASSISTANT ----------------
function setupChatHandlers() {
    document.getElementById('chatForm').addEventListener('submit', async (e) => {
        e.preventDefault();
        const input = document.getElementById('chatInput');
        const msg = input.value.trim();
        if (!msg) return;
        input.value = '';
        await sendChatMessage(msg);
    });

    document.querySelectorAll('.quick-prompt-btn').forEach(btn => {
        btn.addEventListener('click', () => sendChatMessage(btn.textContent.trim()));
    });
}

async function sendChatMessage(message) {
    const chatBox = document.getElementById('chatMessages');
    appendChatBubble('user', 'You', message);

    const thinkingId = 'thinking-' + Date.now();
    chatBox.insertAdjacentHTML('beforeend', `
        <div id="${thinkingId}" class="chat-bubble assistant">
            <div class="chat-sender">Recruitment Assistant</div>
            <div><span class="spinner-border spinner-border-sm me-2" aria-hidden="true"></span>Reviewing candidate information...</div>
        </div>
    `);
    chatBox.scrollTop = chatBox.scrollHeight;

    const selectedJob = document.getElementById('chatJobSelect').value;
    try {
        const res = await fetch('/api/chat', {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({
                message,
                jobDescriptionId: selectedJob ? Number(selectedJob) : null
            })
        });
        const data = await res.json().catch(() => ({}));
        if (!res.ok) throw new Error(friendlyApiError(res, data, 'I could not retrieve that information right now. Please try again.'));
        document.getElementById(thinkingId)?.remove();
        appendChatBubble('assistant', 'Recruitment Assistant', data.reply || 'No response was available.');
    } catch (_) {
        document.getElementById(thinkingId)?.remove();
        appendChatBubble('assistant', 'Recruitment Assistant', 'I could not retrieve that information right now. Please try again.');
    }
}

function appendChatBubble(role, sender, text) {
    const chatBox = document.getElementById('chatMessages');
    const div = document.createElement('div');
    div.className = `chat-bubble ${role}`;
    div.innerHTML = `<div class="chat-sender">${escapeHtml(sender)}</div><div>${escapeHtml(text)}</div>`;
    chatBox.appendChild(div);
    chatBox.scrollTop = chatBox.scrollHeight;
}

// ---------------- HELPERS ----------------
const DEFAULT_SILHOUETTE_SVG = `<svg viewBox="0 0 24 24" width="60%" height="60%" fill="currentColor" aria-hidden="true"><path d="M12 12c2.76 0 5-2.24 5-5s-2.24-5-5-5-5 2.24-5 5 2.24 5 5 5zm0 2c-3.33 0-10 1.67-10 5v3h20v-3c0-3.33-6.67-5-10-5z"/></svg>`;

function renderAvatar(hasPhoto, photoUrl, name, small = false) {
    const smClass = small ? 'avatar-sm' : '';
    const fallbackHtml = `<div class="avatar-fallback ${smClass}">${DEFAULT_SILHOUETTE_SVG}</div>`;
    if (hasPhoto && photoUrl) {
        return `<img src="${photoUrl}" alt="${escapeHtml(name)}" class="avatar-img ${smClass}" onerror="this.style.display='none';this.nextElementSibling.style.display='grid';"><div class="avatar-fallback ${smClass}" style="display:none;">${DEFAULT_SILHOUETTE_SVG}</div>`;
    }
    return fallbackHtml;
}

function scoreClass(score) {
    if (score >= 70) return 'score-high';
    if (score >= 45) return 'score-mid';
    return 'score-low';
}

function suitabilityLabel(score) {
    if (score >= 70) return 'High suitability';
    if (score >= 45) return 'Moderate suitability';
    return 'Low suitability';
}

function scoreTooltip(text) {
    return `<button type="button" class="score-info" data-bs-toggle="tooltip" data-bs-title="${escapeHtml(text)}" aria-label="More information"><i class="bi bi-info-circle"></i></button>`;
}

function initializeScoreTooltips() {
    document.querySelectorAll('[data-bs-toggle="tooltip"]').forEach(el => bootstrap.Tooltip.getOrCreateInstance(el));
}

function friendlyApiError(response, payload, fallback) {
    if (response.status === 401) return /\/api\/auth\/login(?:$|\?)/.test(response.url) ? 'The sign-in details were not recognized. Check your username or email and password.' : 'Your session has ended. Please sign in again.';
    if (response.status === 403) return 'You do not have access to that item.';
    if (response.status === 413) return 'The selected file is too large. Choose a smaller file and try again.';
    const message = typeof payload?.message === 'string' ? payload.message : typeof payload?.error === 'string' ? payload.error : '';
    if (message && message.length <= 180 && !/(exception|stack trace|sql|sqlite| at [\w.$]+\(|\.java:\d|[A-Z]:\\)/i.test(message)) return message;
    return fallback;
}

async function exportCsv(jobId) {
    const button = document.getElementById('exportCsvBtn');
    const feedback = document.getElementById('csvExportFeedback');
    button.disabled = true;
    try {
        const response = await fetch(`/api/screening/export/${jobId}`);
        if (!response.ok) {
            const payload = await response.json().catch(() => ({}));
            throw new Error(friendlyApiError(response, payload, 'We could not download these results. Please try again.'));
        }
        const blob = await response.blob();
        const url = URL.createObjectURL(blob);
        const link = document.createElement('a');
        link.href = url;
        link.download = `screening-results-${jobId}.csv`;
        document.body.appendChild(link);
        link.click();
        link.remove();
        setTimeout(() => URL.revokeObjectURL(url), 1000);
        feedback.textContent = 'Your results download is ready.';
        feedback.className = 'small text-success mt-2';
    } catch (_) {
        feedback.textContent = 'We could not download these results. Please try again.';
        feedback.className = 'small text-danger mt-2';
    } finally {
        button.disabled = !currentResults.length;
    }
}

function progressClass(score) {
    if (score >= 70) return 'bg-success';
    if (score >= 45) return 'bg-warning';
    return 'bg-danger';
}

function truncate(str, max) {
    if (!str) return 'N/A';
    return str.length <= max ? str : str.substring(0, max) + '...';
}

function formatDateTime(dt) {
    if (!dt) return '';
    return dt.replace('T', ' ').substring(0, 16);
}

function escapeHtml(str) {
    if (str === null || str === undefined) return '';
    return String(str)
        .replace(/&/g, '&amp;')
        .replace(/</g, '&lt;')
        .replace(/>/g, '&gt;')
        .replace(/"/g, '&quot;')
        .replace(/'/g, '&#39;');
}
