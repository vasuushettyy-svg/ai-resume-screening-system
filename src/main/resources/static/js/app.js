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
    try {
        const response = await nativeFetch(url, { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(payload) });
        const data = await response.json().catch(() => ({}));
        if (!response.ok) throw new Error(data.message || data.error || 'Unable to complete this request.');
        if (enterAfter) enterApp(data);
        else showAuthAlert('success', 'Account created. Signing you in…');
        return true;
    } catch (error) { showAuthAlert('danger', error.message); return false; }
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
}

async function loadAllInitialData() {
    await Promise.all([loadDashboard(), loadCandidates(), loadJobs()]);
}

// ---------------- DASHBOARD ----------------
async function loadDashboard() {
    try {
        const res = await fetch('/api/dashboard');
        const data = await res.json();

        document.getElementById('kpiResumes').textContent = data.totalResumesUploaded ?? 0;
        document.getElementById('kpiScreened').textContent = data.totalCandidatesScreened ?? 0;
        document.getElementById('kpiJobs').textContent = data.totalJobDescriptions ?? 0;
        document.getElementById('kpiTopCandidate').textContent = data.highestRankedCandidateName || 'N/A';
        document.getElementById('kpiTopScore').textContent = data.highestRankedScore > 0
            ? `Score: ${data.highestRankedScore.toFixed(1)}/100 (${data.highestRankedJobTitle})`
            : 'Score: --';

        const semBadge = document.getElementById('semanticStatusBadge');
        semBadge.innerHTML = `<i class="bi bi-diagram-3 me-1 text-primary"></i>${escapeHtml(data.semanticEngineStatus || 'Ready')}`;

        renderRecentActivity(data.recentActivity || []);
        renderDashboardChart(data.latestTopResults || []);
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
                <span class="badge bg-primary-subtle text-primary">${item.totalCandidatesScreened} screened</span>
            </div>
            <div class="small text-muted mt-1">${escapeHtml(item.summary)}</div>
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
                label: 'Overall Relevance Score (0-100)',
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
    selectedFiles = files.filter(f => /\.(pdf|docx)$/i.test(f.name));
    const preview = document.getElementById('selectedFilesPreview');
    if (!selectedFiles.length) {
        preview.classList.add('d-none');
        showUploadAlert('warning', 'Please choose valid .pdf or .docx resume files.');
        return;
    }
    preview.classList.remove('d-none');
    document.getElementById('selectedFilesCount').textContent = `${selectedFiles.length} file(s) ready to upload`;
    document.getElementById('selectedFilesList').textContent = selectedFiles.map(f => f.name).join(', ');
}

async function uploadSelectedFiles() {
    if (!selectedFiles.length) return;
    const btn = document.getElementById('uploadBtn');
    btn.disabled = true;
    btn.innerHTML = `<span class="spinner-border spinner-border-sm me-1"></span>Extracting...`;

    const formData = new FormData();
    selectedFiles.forEach(f => formData.append('files', f));

    try {
        const res = await fetch('/api/candidates/upload', { method: 'POST', body: formData });
        const data = await res.json();
        if (!res.ok) throw new Error(data.error || 'Upload failed');

        showUploadAlert('success', `Successfully uploaded and extracted ${data.length} resume(s).`);
        selectedFiles = [];
        document.getElementById('selectedFilesPreview').classList.add('d-none');
        document.getElementById('resumeFilesInput').value = '';
        await loadCandidates();
        await loadDashboard();
    } catch (err) {
        showUploadAlert('danger', err.message);
    } finally {
        btn.disabled = false;
        btn.innerHTML = `<i class="bi bi-upload me-1"></i>Upload &amp; Extract Resumes`;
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

function renderCandidatesGrid() {
    const grid = document.getElementById('candidatesGrid');
    document.getElementById('candidateCountBadge').textContent = candidatesCache.length;
    if (!candidatesCache.length) {
        grid.innerHTML = `<div class="col-12"><div class="card border-0 shadow-sm p-4 text-center text-muted">No resumes uploaded yet.</div></div>`;
        return;
    }
    grid.innerHTML = candidatesCache.map(c => `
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
                    <div class="small mb-2"><strong>Est. Experience:</strong> ${c.estimatedExperienceYears} yr(s)</div>
                    <div class="small mb-2"><strong>Education:</strong> <span class="text-muted">${escapeHtml(truncate(c.education, 110))}</span></div>
                    <div class="mb-3">
                        <div class="small fw-semibold mb-1">Technical Skills:</div>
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
    await fetch(`/api/candidates/${id}`, { method: 'DELETE' });
    await loadAllInitialData();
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
        const data = await response.json();
        if (!response.ok) throw new Error(data.message || data.error || 'Photo upload failed');
        await loadCandidates();
        await loadResultsForSelectedJob();
    } catch (error) { alert(error.message); }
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
}

async function previewJdSkills() {
    const text = `${document.getElementById('jobTitleInput').value} ${document.getElementById('jobDescInput').value}`.trim();
    if (!text) return;
    const res = await fetch('/api/jobs/extract-skills', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ text })
    });
    const data = await res.json();
    const box = document.getElementById('jdSkillsPreview');
    if (data.skills && data.skills.length) {
        box.innerHTML = data.skills.map(s => `<span class="skill-chip skill-chip-match">${escapeHtml(s)}</span>`).join('');
    } else {
        box.innerHTML = `<span class="text-muted small">No canonical technical skills detected yet.</span>`;
    }
}

async function saveJob(runImmediately) {
    const title = document.getElementById('jobTitleInput').value.trim();
    const descriptionText = document.getElementById('jobDescInput').value.trim();
    if (!title || !descriptionText) {
        alert('Please provide both a Job Title and Job Description.');
        return;
    }

    const res = await fetch('/api/jobs', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ title, descriptionText })
    });
    const job = await res.json();
    if (!res.ok) {
        alert(job.error || 'Failed to save job description.');
        return;
    }

    await loadJobs();
    if (runImmediately) {
        await executeScreening(job.id);
    } else {
        alert(`Job profile "${job.title}" saved!`);
    }
}

async function executeScreening(jobId) {
    const progress = document.getElementById('screeningProgress');
    progress.classList.remove('d-none');
    try {
        const res = await fetch('/api/screening/run', {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ jobDescriptionId: jobId })
        });
        const data = await res.json();
        if (!res.ok) throw new Error(data.error || 'Screening failed');

        currentResults = data;
        await loadDashboard();
        switchSection('results');
        document.getElementById('resultsJobSelect').value = String(jobId);
        renderResults(data, jobId);
    } catch (err) {
        alert(err.message);
    } finally {
        progress.classList.add('d-none');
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
    container.innerHTML = jobsCache.map(j => `
        <div class="list-group-item">
            <div class="d-flex justify-content-between align-items-start gap-2">
                <div>
                    <div class="fw-semibold">${escapeHtml(j.title)}</div>
                    <div class="small text-muted">${(j.extractedSkills || []).slice(0, 6).join(', ') || 'General'}</div>
                </div>
                <div class="d-flex gap-1">
                    <button class="btn btn-sm btn-primary" onclick="executeScreening(${j.id})">Screen</button>
                    <button class="btn btn-sm btn-outline-danger" onclick="deleteJob(${j.id})"><i class="bi bi-trash"></i></button>
                </div>
            </div>
        </div>
    `).join('');
}

async function deleteJob(id) {
    if (!confirm('Delete this job description and its screening results?')) return;
    await fetch(`/api/jobs/${id}`, { method: 'DELETE' });
    await loadAllInitialData();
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
        if (jobId) window.location.href = `/api/screening/export/${jobId}`;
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
    const res = await fetch(`/api/screening/results/${jobId}`);
    const data = await res.json();
    currentResults = data;
    renderResults(data, jobId);
}

function renderResults(results, jobId) {
    const exportBtn = document.getElementById('exportCsvBtn');
    const chartsRow = document.getElementById('resultsChartsRow');
    const cardsRow = document.getElementById('rankedCardsRow');
    const tbody = document.getElementById('resultsTableBody');

    if (!results || !results.length) {
        exportBtn.disabled = true;
        chartsRow.classList.add('d-none');
        cardsRow.innerHTML = '';
        tbody.innerHTML = `<tr><td colspan="10" class="text-center text-muted py-4">No screening results for this job yet. Click "Re-screen" to run AI evaluation.</td></tr>`;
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
                        <span class="score-pill ${scoreClass(r.overallScore)}">${r.overallScore.toFixed(1)}%</span>
                    </div>
                    <div class="progress mb-3" style="height: 8px;">
                        <div class="progress-bar ${progressClass(r.overallScore)}" style="width: ${r.overallScore}%"></div>
                    </div>
                    <div class="small mb-2">
                        <strong>Matched:</strong>
                        ${(r.matchedSkills || []).slice(0, 5).map(s => `<span class="skill-chip skill-chip-match">${escapeHtml(s)}</span>`).join('') || '<span class="text-muted">None</span>'}
                    </div>
                    <div class="small mb-3">
                        <strong>Missing:</strong>
                        ${(r.missingSkills || []).slice(0, 4).map(s => `<span class="skill-chip skill-chip-miss">${escapeHtml(s)}</span>`).join('') || '<span class="text-success">None</span>'}
                    </div>
                    <div class="mt-auto pt-2 border-top d-flex justify-content-between align-items-center">
                        <small class="text-muted">Weka ML: ${r.wekaScore.toFixed(1)} | Sem: ${r.semanticScore.toFixed(1)}</small>
                        <button class="btn btn-sm btn-outline-primary" onclick="openResultDetailModal(${r.candidateId})">Inspect</button>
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
                        <small class="text-muted">${r.estimatedExperienceYears} yrs exp</small>
                    </div>
                </div>
            </td>
            <td><span class="score-pill ${scoreClass(r.overallScore)}">${r.overallScore.toFixed(1)}</span></td>
            <td>${r.skillMatchScore.toFixed(1)}</td>
            <td>${r.semanticScore.toFixed(1)}</td>
            <td>${r.tfidfScore.toFixed(1)}</td>
            <td>${r.wekaScore.toFixed(1)}</td>
            <td>${(r.matchedSkills || []).map(s => `<span class="skill-chip skill-chip-match">${escapeHtml(s)}</span>`).join('') || '-'}</td>
            <td>${(r.missingSkills || []).map(s => `<span class="skill-chip skill-chip-miss">${escapeHtml(s)}</span>`).join('') || '<span class="text-success small">None</span>'}</td>
            <td><button class="btn btn-sm btn-outline-primary" onclick="openResultDetailModal(${r.candidateId})">Details</button></td>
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
                { label: 'Overall', data: top.map(r => r.overallScore), backgroundColor: '#0F766E' },
                { label: 'Skill Match', data: top.map(r => r.skillMatchScore), backgroundColor: '#1E293B' },
                { label: 'Semantic (ONNX)', data: top.map(r => r.semanticScore), backgroundColor: '#0284C7' },
                { label: 'Weka ML', data: top.map(r => r.wekaScore), backgroundColor: '#D97706' }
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
            labels: ['Skills', 'Semantic', 'TF-IDF', 'Projects', 'Experience', 'Weka ML'],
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
    document.getElementById('modalTitle').textContent = `${c.fullName} — Extracted Resume Profile`;
    document.getElementById('modalBody').innerHTML = `
        <div class="d-flex align-items-center gap-3 mb-3">
            ${renderAvatar(c.hasPhoto, c.photoUrl, c.fullName)}
            <div>
                <h5 class="mb-0">${escapeHtml(c.fullName)}</h5>
                <div class="small text-muted">${escapeHtml(c.originalFileName)} &bull; Display photo used strictly for UI</div>
            </div>
        </div>
        <h6 class="text-primary fw-semibold mt-3">Extracted Resume Information</h6>
        <p class="small"><strong>Estimated Experience:</strong> ${c.estimatedExperienceYears} year(s)</p>
        <p class="small"><strong>Technical Skills:</strong><br>${(c.technicalSkills || []).map(s => `<span class="skill-chip skill-chip-neutral">${escapeHtml(s)}</span>`).join('') || 'None'}</p>
        <p class="small"><strong>Education:</strong><br>${escapeHtml(c.education).replace(/\n/g, '<br>')}</p>
        <p class="small"><strong>Projects:</strong><br>${escapeHtml(c.projects).replace(/\n/g, '<br>')}</p>
        <p class="small"><strong>Work Experience:</strong><br>${escapeHtml(c.workExperience).replace(/\n/g, '<br>')}</p>
    `;
    detailModalInstance.show();
}

function openResultDetailModal(candidateId) {
    const r = currentResults.find(x => x.candidateId === candidateId);
    if (!r) return;
    document.getElementById('modalTitle').textContent = `#${r.rankPosition} ${r.candidateName} — Profile & AI Score Explanation`;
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
                <div class="small text-muted">Overall Relevance Score</div>
                <span class="score-pill ${scoreClass(r.overallScore)} fs-6">${r.overallScore.toFixed(1)} / 100</span>
            </div>
        </div>

        <div class="mb-3">
            <h6 class="text-primary fw-semibold"><i class="bi bi-clipboard-data me-1"></i>Automated Screening Breakdown (Decision Support Only)</h6>
            <div class="row g-2 small mb-2">
                <div class="col-6 col-md-4"><div class="p-2 border rounded">Skill Match (30%): <strong>${r.skillMatchScore.toFixed(1)}</strong></div></div>
                <div class="col-6 col-md-4"><div class="p-2 border rounded">Semantic (22%): <strong>${r.semanticScore.toFixed(1)}</strong></div></div>
                <div class="col-6 col-md-4"><div class="p-2 border rounded">Projects (15%): <strong>${r.projectRelevanceScore.toFixed(1)}</strong></div></div>
                <div class="col-6 col-md-4"><div class="p-2 border rounded">TF-IDF (13%): <strong>${r.tfidfScore.toFixed(1)}</strong></div></div>
                <div class="col-6 col-md-4"><div class="p-2 border rounded">Experience (10%): <strong>${r.experienceRelevanceScore.toFixed(1)}</strong></div></div>
                <div class="col-6 col-md-4"><div class="p-2 border rounded">Weka ML (10%): <strong>${r.wekaScore.toFixed(1)}</strong></div></div>
            </div>
            <div class="p-2 bg-light rounded border small mb-2">
                <strong>Score Explanation:</strong> ${escapeHtml(r.explanation)}
            </div>
            <div class="small mb-1"><strong>Matched Skills:</strong> ${(r.matchedSkills || []).map(s => `<span class="skill-chip skill-chip-match">${escapeHtml(s)}</span>`).join('') || 'None'}</div>
            <div class="small"><strong>Missing Skills:</strong> ${(r.missingSkills || []).map(s => `<span class="skill-chip skill-chip-miss">${escapeHtml(s)}</span>`).join('') || '<span class="text-success">None</span>'}</div>
        </div>

        <hr>
        <h6 class="text-secondary fw-semibold"><i class="bi bi-file-earmark-text me-1"></i>Extracted Resume Information</h6>
        <p class="small"><strong>Education:</strong><br>${escapeHtml(r.education).replace(/\n/g, '<br>')}</p>
        <p class="small"><strong>Projects:</strong><br>${escapeHtml(r.projects).replace(/\n/g, '<br>')}</p>
        <p class="small"><strong>Work Experience:</strong><br>${escapeHtml(r.workExperience).replace(/\n/g, '<br>')}</p>
    `;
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
            <div class="chat-sender">Candidate Query Assistant</div>
            <div><span class="spinner-border spinner-border-sm me-2"></span>Querying candidate records and screening results...</div>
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
        const data = await res.json();
        document.getElementById(thinkingId)?.remove();
        appendChatBubble('assistant', data.modelUsed || 'Candidate Query Assistant', data.reply || data.error || 'No response.');
    } catch (err) {
        document.getElementById(thinkingId)?.remove();
        appendChatBubble('assistant', 'System', 'Failed to reach chat endpoint: ' + err.message);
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
