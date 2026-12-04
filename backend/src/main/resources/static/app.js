// Digital Evidence Graph & Logic Lab Application Script (Verity Aesthetic)

let activeProjectId = null;
let graphData = { nodes: [], edges: [] };
let rawGraphState = { nodes: [], edges: [], claims: [] };
let selectedNode = null;
let transform = { x: 0, y: 0, k: 1 };
let isDragging = false;
let draggedNode = null;
let dragStart = { x: 0, y: 0 };
let currentUser = null;
let currentAuthMode = "login";

const API_BASE = (() => {
  const loc = window.location;
  if (loc.protocol.startsWith("http") && loc.port === "8080") {
    return loc.origin;
  }
  return "http://localhost:8080";
})();

// Canvas Initialization
const canvas = document.getElementById("graphCanvas");
const ctx = canvas.getContext("2d");

function resizeCanvas() {
  if (!canvas || !canvas.parentElement) return;
  const rect = canvas.parentElement.getBoundingClientRect();
  if (rect.width > 0 && rect.height > 0) {
    canvas.width = rect.width;
    canvas.height = rect.height;
  } else {
    canvas.width = 900;
    canvas.height = 600;
  }
  renderGraph();
}
window.addEventListener("resize", resizeCanvas);

// --- Initialization ---
document.addEventListener("DOMContentLoaded", () => {
  setupCanvasEvents();
  initAuth();
  loadDbmsSchema();
  testTautology();
});

// --- Authentication & View State System ---
function initAuth() {
  const saved = localStorage.getItem("deg_user");
  if (saved) {
    try {
      currentUser = JSON.parse(saved);
    } catch (e) {
      currentUser = null;
    }
  } else {
    currentUser = null;
  }

  if (currentUser) {
    showDashboardView();
  } else {
    showLandingView();
  }
}

function showLandingView() {
  document.getElementById("landingView").classList.add("active");
  document.getElementById("dashboardView").classList.remove("active");
  document.getElementById("workspaceView").classList.remove("active");
  document.getElementById("globalNav").style.display = "flex";

  document.getElementById("unauthActions").style.display = "flex";
  document.getElementById("authActions").style.display = "none";
}

async function showDashboardView() {
  if (!currentUser) {
    openAuthModal("login");
    return;
  }

  document.getElementById("landingView").classList.remove("active");
  document.getElementById("dashboardView").classList.add("active");
  document.getElementById("workspaceView").classList.remove("active");
  document.getElementById("globalNav").style.display = "flex";

  document.getElementById("unauthActions").style.display = "none";
  document.getElementById("authActions").style.display = "flex";

  const username = currentUser.username || "User";
  document.getElementById("usernameDisplay").textContent = username;
  document.getElementById("dashUsername").textContent = username;

  await fetchProjectsForDashboard();
}

async function openProjectWorkspace(projectId) {
  if (!projectId) return;
  activeProjectId = projectId;

  document.getElementById("landingView").classList.remove("active");
  document.getElementById("dashboardView").classList.remove("active");
  document.getElementById("workspaceView").classList.add("active");
  document.getElementById("globalNav").style.display = "none";

  const userSpan = document.getElementById("workspaceUsername");
  if (userSpan && currentUser) {
    userSpan.textContent = currentUser.username || "User";
  }

  resizeCanvas();
  await loadProjectDetails(projectId);
  switchTab("graphTab");
}

function handleBrandClick() {
  if (currentUser) {
    showDashboardView();
  } else {
    showLandingView();
  }
}

function openAuthModal(mode) {
  currentAuthMode = mode || "login";
  setAuthMode(currentAuthMode);
  const errorEl = document.getElementById("authErrorMsg");
  if (errorEl) {
    errorEl.textContent = "";
    errorEl.style.display = "none";
  }
  const uInput = document.getElementById("authUsername");
  const pInput = document.getElementById("authPassword");
  if (uInput) uInput.value = "";
  if (pInput) pInput.value = "";
  const modal = document.getElementById("authModal");
  if (modal) {
    modal.classList.add("open");
    setTimeout(() => { if (uInput) uInput.focus(); }, 100);
  }
}

function setAuthMode(mode) {
  currentAuthMode = mode;
  const isRegister = mode === "register";
  document.getElementById("authModalTitle").textContent = isRegister ? "Create Account" : "Sign In";
  document.getElementById("authSubmitBtn").textContent = isRegister ? "Register" : "Sign In";
  document.getElementById("authEmailField").style.display = isRegister ? "block" : "none";
  document.getElementById("authTabLogin").className = isRegister ? "tab-link" : "tab-link active";
  document.getElementById("authTabRegister").className = isRegister ? "tab-link active" : "tab-link";
  const errorEl = document.getElementById("authErrorMsg");
  if (errorEl) errorEl.style.display = "none";
}

async function submitAuth() {
  const username = document.getElementById("authUsername").value.trim();
  const password = document.getElementById("authPassword").value;
  const email = document.getElementById("authEmail").value.trim();
  const errorEl = document.getElementById("authErrorMsg");
  const submitBtn = document.getElementById("authSubmitBtn");

  if (!username || !password) {
    errorEl.textContent = "Please enter both username and password.";
    errorEl.style.display = "block";
    return;
  }

  const endpoint = currentAuthMode === "register" ? "/api/auth/register" : "/api/auth/login";
  const payload = currentAuthMode === "register" ? { username, email, password } : { username, password };

  const origBtnText = submitBtn ? submitBtn.textContent : "Submit";
  if (submitBtn) {
    submitBtn.textContent = "Authenticating...";
    submitBtn.disabled = true;
  }
  errorEl.style.display = "none";

  try {
    const res = await fetch(`${API_BASE}${endpoint}`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(payload)
    });
    const data = await res.json();
    if (!res.ok || !data.success) {
      errorEl.textContent = data.message || "Authentication failed.";
      errorEl.style.display = "block";
      return;
    }

    currentUser = { id: data.userId, username: data.username, email: data.email, token: data.token };
    localStorage.setItem("deg_user", JSON.stringify(currentUser));
    closeModal("authModal");
    await showDashboardView();
  } catch (err) {
    console.error("Auth error:", err);
    errorEl.textContent = "Connection error: Could not reach backend at " + API_BASE + ". Please ensure Spring Boot is running.";
    errorEl.style.display = "block";
  } finally {
    if (submitBtn) {
      submitBtn.textContent = origBtnText;
      submitBtn.disabled = false;
    }
  }
}

function signOut() {
  localStorage.removeItem("deg_user");
  currentUser = null;
  showLandingView();
}

// --- Dashboard Projects Grid ---
async function fetchProjectsForDashboard() {
  const grid = document.getElementById("projectsGrid");
  grid.innerHTML = '<div style="color: var(--text-muted); font-size: 0.9rem; padding: 2rem 0;">Loading projects...</div>';

  try {
    const userId = currentUser ? currentUser.id : "user_default";
    const res = await fetch(`${API_BASE}/api/projects?userId=${encodeURIComponent(userId)}`);
    let projects = await res.json();

    if (!Array.isArray(projects) || projects.length === 0) {
      grid.innerHTML = `
        <div class="empty-dashboard-card" style="grid-column: 1 / -1;">
          <div class="empty-state-icon"><span class="ui-icon ui-icon-xl ui-icon-folder" aria-hidden="true"></span></div>
          <h3 style="font-size: 1.25rem; font-weight: 700; color: var(--text-main); margin-bottom: 0.5rem;">No Research Projects Yet</h3>
          <p style="font-size: 0.875rem; color: var(--text-muted); line-height: 1.5; margin-bottom: 1.5rem;">
            Create your first research project to ingest documents, extract claims with local Ollama, and visualize the evidence graph.
          </p>
          <button class="btn-blue" onclick="openNewProjectModal()"><span class="ui-icon ui-icon-plus" aria-hidden="true"></span>Create First Project</button>
        </div>
      `;
      updateProjectDropdown([]);
      return;
    }

    updateProjectDropdown(projects);
    grid.innerHTML = "";

    projects.forEach(p => {
      const docs = p.stats?.documents || 0;
      const entities = p.stats?.entities || 0;
      const claims = p.stats?.claims || 0;
      const conflicts = p.stats?.conflicts || 0;

      const card = document.createElement("div");
      card.className = "project-card";
      card.innerHTML = `
        <div class="project-card-header">
          <div class="project-card-name">${escapeHtml(p.name)}</div>
          <span class="chip" style="background: #eff6ff; color: #2563eb; font-weight: 700;">v${p.graphVersion || 1}</span>
        </div>
        <div class="project-card-desc">${escapeHtml(p.description || "Forensic evidence project")}</div>
        <div class="project-chips">
          <span class="chip"><span class="ui-icon ui-icon-sm ui-icon-doc" aria-hidden="true"></span>${docs} docs</span>
          <span class="chip"><span class="ui-icon ui-icon-sm ui-icon-cube" aria-hidden="true"></span>${entities} entities</span>
          <span class="chip"><span class="ui-icon ui-icon-sm ui-icon-link" aria-hidden="true"></span>${claims} claims</span>
          ${conflicts > 0
            ? `<span class="chip chip-conflict"><span class="ui-icon ui-icon-sm ui-icon-alert" aria-hidden="true"></span>${conflicts} contradictions</span>`
            : `<span class="chip chip-clear"><span class="ui-icon ui-icon-sm ui-icon-check" aria-hidden="true"></span>0 conflicts</span>`}
        </div>
        <div class="project-card-actions">
          <button class="btn-blue" style="flex: 1;" onclick="openProjectWorkspace('${escapeAttr(p.id)}')">Open Evidence Graph <span class="ui-icon ui-icon-arrow-right" aria-hidden="true"></span></button>
          <button class="btn-minimal" onclick="openResearchMoreForProject('${escapeAttr(p.id)}')">Research More!</button>
          <button class="btn-minimal" style="color: #dc2626;" onclick="deleteProject('${escapeAttr(p.id)}')" title="Delete Project" aria-label="Delete Project"><span class="ui-icon ui-icon-close" aria-hidden="true"></span></button>
        </div>
      `;
      grid.appendChild(card);
    });
  } catch (err) {
    grid.innerHTML = `<div style="color: #dc2626; font-size: 0.875rem;">Failed to load projects: ${escapeHtml(err.message)}</div>`;
  }
}

function updateProjectDropdown(projects) {
  const select = document.getElementById("projectSelect");
  if (!select) return;
  select.innerHTML = "";
  projects.forEach(p => {
    const opt = document.createElement("option");
    opt.value = p.id;
    opt.textContent = p.name;
    if (p.id === activeProjectId) opt.selected = true;
    select.appendChild(opt);
  });
}

function openResearchMoreForProject(projectId) {
  activeProjectId = projectId;
  openResearchMoreModal();
}

async function deleteProject(projectId) {
  if (!confirm("Are you sure you want to delete this research project?")) return;
  try {
    const res = await fetch(`${API_BASE}/api/projects/${encodeURIComponent(projectId)}`, { method: "DELETE" });
    if (res.ok) {
      if (activeProjectId === projectId) activeProjectId = null;
      await fetchProjectsForDashboard();
    } else {
      alert("Failed to delete project.");
    }
  } catch (e) {
    alert("Error: " + e.message);
  }
}

function escapeHtml(text) {
  if (text === null || text === undefined) return "";
  return String(text)
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;")
    .replace(/'/g, "&#39;");
}

function escapeAttr(text) {
  return escapeHtml(text);
}

// --- Tab Navigation ---
function switchTab(tabId) {
  document.querySelectorAll(".tab-pane").forEach(el => el.classList.remove("active"));
  document.querySelectorAll(".tab-link").forEach(el => el.classList.remove("active"));

  const pane = document.getElementById(tabId);
  if (pane) pane.classList.add("active");

  const tabLinks = Array.from(document.querySelectorAll(".tabs-group .tab-link"));
  const tabNames = ["graphTab", "conflictsTab", "timelineTab", "provenanceTab", "dmLabTab", "dbmsTab"];
  const idx = tabNames.indexOf(tabId);
  if (idx !== -1 && tabLinks[idx]) {
    tabLinks[idx].classList.add("active");
  }

  if (tabId === "graphTab") {
    resizeCanvas();
  } else if (tabId === "conflictsTab") {
    loadConflictsTab();
  } else if (tabId === "timelineTab") {
    loadTimelineTab();
  } else if (tabId === "provenanceTab") {
    loadProvenanceTab();
  } else if (tabId === "dmLabTab") {
    loadLogicLabData();
  } else if (tabId === "dbmsTab") {
    loadDbmsReports();
  }
}

function onProjectChange() {
  activeProjectId = document.getElementById("projectSelect").value;
  const select = document.getElementById("projectSelect");
  const selectedText = select.options[select.selectedIndex].text;
  document.getElementById("activeProjectTitle").textContent = selectedText;
  loadProjectDetails(activeProjectId);
}

async function loadProjectDetails(projectId) {
  if (!projectId) return;
  try {
    const pRes = await fetch(`${API_BASE}/api/projects/${encodeURIComponent(projectId)}`);
    const proj = await pRes.json();
    document.getElementById("activeProjectTitle").textContent = proj.name || "Verity";
    if (proj.stats) {
      document.getElementById("statDocs").textContent = `${proj.stats.documents || 0} documents`;
      const totalNodes = (proj.stats.documents || 0) + (proj.stats.entities || 0) + (proj.stats.claims || 0);
      document.getElementById("statNodes").textContent = `${totalNodes} graph nodes`;
      document.getElementById("statConflicts").textContent = `${proj.stats.conflicts || 0} potential contradiction reports`;
    }

    await loadEvidenceGraph(projectId);
  } catch (err) {
    console.error("Error loading project:", err);
  }
}

// --- Graph Construction, Filtering & Physics Layout ---
async function loadEvidenceGraph(projectId) {
  try {
    const [res, claimsRes] = await Promise.all([
      fetch(`${API_BASE}/api/projects/${encodeURIComponent(projectId)}/graph`),
      fetch(`${API_BASE}/api/projects/${encodeURIComponent(projectId)}/claims`)
    ]);
    const data = await res.json();
    const claims = await claimsRes.json();

    rawGraphState = {
      nodes: Array.isArray(data.nodes) ? data.nodes : [],
      edges: Array.isArray(data.edges) ? data.edges : [],
      claims: Array.isArray(claims) ? claims : []
    };

    applyGraphFilters(true);
  } catch (err) {
    console.error("Failed to load evidence graph:", err);
  }
}

function applyGraphFilters(shouldRelayout = false) {
  const searchEl = document.getElementById("graphSearchInput");
  const query = searchEl ? searchEl.value.trim().toLowerCase() : "";
  const showDocs = document.getElementById("filterDocs") ? document.getElementById("filterDocs").checked : true;
  const showClaims = document.getElementById("filterClaims") ? document.getElementById("filterClaims").checked : true;
  const showEntities = document.getElementById("filterEntities") ? document.getElementById("filterEntities").checked : true;

  // Preserve existing coordinates when toggling filters without a full reload
  const prevPos = new Map();
  if (!shouldRelayout) {
    graphData.nodes.forEach(n => prevPos.set(n.id, { x: n.x, y: n.y }));
  }

  const width = canvas.width || 900;
  const height = canvas.height || 600;
  const allNodes = [];

  const docNodes = rawGraphState.nodes.filter(n => n.kind === "DOCUMENT");
  const claimNodes = rawGraphState.claims;
  const entNodes = rawGraphState.nodes.filter(n => n.kind === "ENTITY");

  const ringScale = Math.max(1, Math.sqrt((docNodes.length + claimNodes.length + entNodes.length) / 15));

  if (showDocs) {
    docNodes.forEach((n, idx) => {
      const id = n.id;
      const old = prevPos.get(id);
      const angle = (idx / Math.max(1, docNodes.length)) * 2 * Math.PI;
      const radius = 220 * ringScale;
      allNodes.push({
        ...n,
        kind: "DOCUMENT",
        x: old ? old.x : width / 2 + Math.cos(angle) * radius,
        y: old ? old.y : height / 2 + Math.sin(angle) * radius,
        vx: 0,
        vy: 0,
        width: 140,
        height: 80
      });
    });
  }

  if (showClaims) {
    claimNodes.forEach((c, idx) => {
      const id = "claim_" + c.id;
      const old = prevPos.get(id);
      const angle = (idx / Math.max(1, claimNodes.length)) * 2 * Math.PI + 0.3;
      const radius = (130 + (idx % 3) * 65) * ringScale;
      const labelText = c.text || `${c.predicate || "CLAIM"}`;
      allNodes.push({
        id,
        label: labelText,
        kind: "CLAIM",
        claimData: c,
        x: old ? old.x : width / 2 + Math.cos(angle) * radius,
        y: old ? old.y : height / 2 + Math.sin(angle) * radius,
        vx: 0,
        vy: 0,
        width: Math.min(220, Math.max(120, labelText.length * 6.5 + 20)),
        height: 24
      });
    });
  }

  if (showEntities) {
    const entityNodeIds = new Set(entNodes.map(n => n.id));
    const claimNodeById = new Map(
      allNodes.filter(n => n.kind === "CLAIM").map(n => [n.claimData.id, n])
    );
    const claimsByEntityId = new Map();
    claimNodes.forEach(c => {
      const claimNode = claimNodeById.get(c.id);
      if (!claimNode) return;
      [c.subjectId, c.objectId].forEach(entityId => {
        if (!entityId) return;
        const entityNodeId = "ent_" + entityId;
        if (!entityNodeIds.has(entityNodeId)) return;
        if (!claimsByEntityId.has(entityNodeId)) claimsByEntityId.set(entityNodeId, []);
        claimsByEntityId.get(entityNodeId).push(claimNode);
      });
    });
    let unlinkedIndex = 0;
    entNodes.forEach((n, idx) => {
      const id = n.id;
      const old = prevPos.get(id);
      const linkedClaims = claimsByEntityId.get(id) || [];
      let initialX;
      let initialY;
      if (linkedClaims.length > 0) {
        // Seed claimed entities beside the claims that actually name them.
        // The existing claim edges then pull the nodes into a connected cluster.
        const centerX = linkedClaims.reduce((sum, claim) => sum + claim.x, 0) / linkedClaims.length;
        const centerY = linkedClaims.reduce((sum, claim) => sum + claim.y, 0) / linkedClaims.length;
        const angle = ((idx * 137.508) % 360) * Math.PI / 180;
        const radius = 42 + (idx % 3) * 10;
        initialX = centerX + Math.cos(angle) * radius;
        initialY = centerY + Math.sin(angle) * radius;
      } else {
        // Keep genuinely unlinked entities visible and selectable near the graph;
        // do not draw a made-up relationship to make them appear connected.
        const angle = (unlinkedIndex / Math.max(1, entNodes.length)) * 2 * Math.PI + 0.6;
        const radius = 190 + Math.floor(unlinkedIndex / 24) * 55;
        initialX = width / 2 + Math.cos(angle) * radius;
        initialY = height / 2 + Math.sin(angle) * radius;
        unlinkedIndex++;
      }
      allNodes.push({
        ...n,
        kind: "ENTITY",
        x: old ? old.x : initialX,
        y: old ? old.y : initialY,
        vx: 0,
        vy: 0,
        radius: 9
      });
    });
  }

  // Apply text query filter (keep matched nodes plus their directly connected neighbors)
  let filteredNodes = allNodes;
  const rawEdges = [];
  const displayedEntityIds = new Set(entNodes.map(n => n.id));
  if (showClaims) {
    rawGraphState.claims.forEach(c => {
      if (c.subjectId && showEntities && displayedEntityIds.has("ent_" + c.subjectId)) {
        rawEdges.push({ from: "claim_" + c.id, to: "ent_" + c.subjectId, label: "HasSubject" });
      }
      if (c.objectId && showEntities && displayedEntityIds.has("ent_" + c.objectId)) {
        rawEdges.push({ from: "claim_" + c.id, to: "ent_" + c.objectId, label: "HasObject" });
      }
      if (c.documentId && showDocs) {
        rawEdges.push({ from: "claim_" + c.id, to: "doc_" + c.documentId, label: "Source" });
      }
    });
  }
  if (showEntities) {
    rawGraphState.edges.forEach(e => {
      rawEdges.push({
        from: e.from,
        to: e.to,
        label: `${e.label || "Related"} · ${e.evidenceStatus || "UNVERIFIED"}`,
        evidenceStatus: e.evidenceStatus || "UNVERIFIED",
        supportingClaimIds: e.supportingClaimIds || [],
        evidenceFragmentIds: e.evidenceFragmentIds || [],
        sourceDocumentIds: e.sourceDocumentIds || []
      });
    });
  }

  if (query) {
    const matchedIds = new Set(
      allNodes.filter(n => (n.label || "").toLowerCase().includes(query)).map(n => n.id)
    );
    const neighborIds = new Set(matchedIds);
    rawEdges.forEach(edge => {
      if (matchedIds.has(edge.from)) neighborIds.add(edge.to);
      if (matchedIds.has(edge.to)) neighborIds.add(edge.from);
    });
    filteredNodes = allNodes.filter(n => neighborIds.has(n.id));
  }

  const activeIds = new Set(filteredNodes.map(n => n.id));
  graphData.nodes = filteredNodes;
  graphData.edges = rawEdges.filter(e => activeIds.has(e.from) && activeIds.has(e.to));

  if (shouldRelayout || prevPos.size === 0) {
    runPhysicsSimulation();
    fitGraphToViewport();
  } else {
    renderGraph();
  }
}

function runPhysicsSimulation() {
  const nodes = graphData.nodes;
  const edges = graphData.edges;
  if (nodes.length === 0) return;

  const nodeById = new Map(nodes.map(n => [n.id, n]));
  const width = canvas.width || 900;
  const height = canvas.height || 600;
  const cx = width / 2;
  const cy = height / 2;

  const kRepulsion = 8500;
  const kSpring = 0.035;
  const kGravity = 0.012;
  const damping = 0.80;
  const iterations = nodes.length > 150 ? 80 : 130;

  for (let step = 0; step < iterations; step++) {
    // Repulsion
    for (let i = 0; i < nodes.length; i++) {
      const ni = nodes[i];
      for (let j = i + 1; j < nodes.length; j++) {
        const nj = nodes[j];
        const dx = nj.x - ni.x;
        const dy = nj.y - ni.y;
        const distSq = dx * dx + dy * dy;
        const dist = Math.sqrt(distSq) || 1;
        if (dist < 420) {
          const force = Math.min(25, kRepulsion / (distSq + 40));
          const fx = (dx / dist) * force;
          const fy = (dy / dist) * force;
          ni.vx -= fx;
          ni.vy -= fy;
          nj.vx += fx;
          nj.vy += fy;
        }
      }
      // Gentle gravity toward center so disconnected components stay in view
      ni.vx += (cx - ni.x) * kGravity;
      ni.vy += (cy - ni.y) * kGravity;
    }

    // Springs (O(1) endpoint lookup)
    for (let eIdx = 0; eIdx < edges.length; eIdx++) {
      const edge = edges[eIdx];
      const source = nodeById.get(edge.from);
      const target = nodeById.get(edge.to);
      if (source && target) {
        const dx = target.x - source.x;
        const dy = target.y - source.y;
        const dist = Math.sqrt(dx * dx + dy * dy) || 1;
        const targetDist = 145;
        const force = (dist - targetDist) * kSpring;
        const fx = (dx / dist) * force;
        const fy = (dy / dist) * force;
        source.vx += fx;
        source.vy += fy;
        target.vx -= fx;
        target.vy -= fy;
      }
    }

    // Positions update
    for (let i = 0; i < nodes.length; i++) {
      const n = nodes[i];
      n.x += n.vx * damping;
      n.y += n.vy * damping;
      n.vx *= damping;
      n.vy *= damping;
    }
  }
}

function fitGraphToViewport() {
  const nodes = graphData.nodes;
  if (!nodes || nodes.length === 0) {
    transform = { x: 0, y: 0, k: 1 };
    renderGraph();
    return;
  }

  let minX = Infinity, minY = Infinity, maxX = -Infinity, maxY = -Infinity;
  nodes.forEach(n => {
    const hw = (n.width || (n.radius || 9) * 2) / 2 + 24;
    const hh = (n.height || (n.radius || 9) * 2) / 2 + 24;
    if (n.x - hw < minX) minX = n.x - hw;
    if (n.x + hw > maxX) maxX = n.x + hw;
    if (n.y - hh < minY) minY = n.y - hh;
    if (n.y + hh > maxY) maxY = n.y + hh;
  });

  const cw = canvas.width || 900;
  const ch = canvas.height || 600;
  const graphW = Math.max(100, maxX - minX);
  const graphH = Math.max(100, maxY - minY);
  const padding = 48;
  const scale = Math.min(1.25, Math.max(0.2, Math.min((cw - padding) / graphW, (ch - padding) / graphH)));
  const gcx = (minX + maxX) / 2;
  const gcy = (minY + maxY) / 2;

  transform = {
    k: scale,
    x: cw / 2 - gcx * scale,
    y: ch / 2 - gcy * scale
  };
  renderGraph();
}

// --- Canvas Rendering ---
function renderGraph() {
  if (!ctx) return;
  ctx.save();
  ctx.clearRect(0, 0, canvas.width, canvas.height);

  ctx.fillStyle = "#f8fafc";
  ctx.fillRect(0, 0, canvas.width, canvas.height);

  if (graphData.nodes.length === 0) {
    ctx.restore();
    ctx.save();
    ctx.fillStyle = "#475569";
    ctx.font = "bold 14px -apple-system, BlinkMacSystemFont, sans-serif";
    ctx.textAlign = "center";
    ctx.textBaseline = "middle";
    ctx.fillText("No matching documents, claims, or entities to display.", canvas.width / 2, canvas.height / 2 - 12);
    ctx.fillStyle = "#94a3b8";
    ctx.font = "12px -apple-system, BlinkMacSystemFont, sans-serif";
    ctx.fillText("Click '+ Research More!' above to upload files & extract evidence.", canvas.width / 2, canvas.height / 2 + 14);
    ctx.restore();
    return;
  }

  ctx.translate(transform.x, transform.y);
  ctx.scale(transform.k, transform.k);

  const nodeById = new Map(graphData.nodes.map(n => [n.id, n]));

  // 1. Draw Edges
  graphData.edges.forEach(edge => {
    const source = nodeById.get(edge.from);
    const target = nodeById.get(edge.to);
    if (!source || !target) return;

    ctx.beginPath();
    ctx.moveTo(source.x, source.y);
    ctx.lineTo(target.x, target.y);
    const edgeColors = { VERIFIED: "#16a34a", UNVERIFIED: "#d97706", INFERRED: "#0284c7", CONTRADICTED: "#dc2626" };
    ctx.strokeStyle = edgeColors[edge.evidenceStatus] || "#cbd5e1";
    ctx.lineWidth = edge.evidenceStatus ? 1.8 : 1.0;
    ctx.stroke();

    if (edge.label && edge.label !== "Source" && graphData.edges.length <= 160) {
      const midX = (source.x + target.x) / 2;
      const midY = (source.y + target.y) / 2;
      ctx.fillStyle = "#64748b";
      ctx.font = "8px sans-serif";
      ctx.textAlign = "center";
      ctx.textBaseline = "middle";
      ctx.fillText(edge.label, midX, midY - 3);
    }
  });

  // 2. Draw Nodes
  graphData.nodes.forEach(node => {
    const isSelected = selectedNode && selectedNode.id === node.id;

    if (node.kind === "DOCUMENT") {
      drawReferenceCylinder(ctx, node, isSelected);
    } else if (node.kind === "CLAIM") {
      drawReferenceClaimBox(ctx, node, isSelected);
    } else {
      drawReferenceEntityNode(ctx, node, isSelected);
    }
  });

  ctx.restore();
}

function drawReferenceCylinder(ctx, node, isSelected) {
  const w = node.width || 140;
  const h = node.height || 80;
  const rx = w / 2;
  const ry = 14;
  const x = node.x;
  const y = node.y;

  ctx.save();
  if (isSelected) {
    ctx.shadowColor = "#3b82f6";
    ctx.shadowBlur = 12;
  }

  const bodyGrad = ctx.createLinearGradient(x - rx, y, x + rx, y);
  bodyGrad.addColorStop(0, "#cbd5e1");
  bodyGrad.addColorStop(0.2, "#e2e8f0");
  bodyGrad.addColorStop(0.5, "#dbeafe");
  bodyGrad.addColorStop(0.8, "#bfdbfe");
  bodyGrad.addColorStop(1, "#cbd5e1");

  ctx.fillStyle = bodyGrad;
  ctx.strokeStyle = isSelected ? "#2563eb" : "#64748b";
  ctx.lineWidth = isSelected ? 2.5 : 1.2;

  ctx.beginPath();
  ctx.moveTo(x - rx, y - h / 2 + ry);
  ctx.lineTo(x - rx, y + h / 2 - ry);
  ctx.ellipse(x, y + h / 2 - ry, rx, ry, 0, Math.PI, 0, true);
  ctx.lineTo(x + rx, y - h / 2 + ry);
  ctx.closePath();
  ctx.fill();
  ctx.stroke();

  const topGrad = ctx.createLinearGradient(x - rx, y - h / 2, x + rx, y - h / 2);
  topGrad.addColorStop(0, "#e2e8f0");
  topGrad.addColorStop(0.5, "#eff6ff");
  topGrad.addColorStop(1, "#dbeafe");

  ctx.fillStyle = topGrad;
  ctx.beginPath();
  ctx.ellipse(x, y - h / 2 + ry, rx, ry, 0, 0, 2 * Math.PI);
  ctx.fill();
  ctx.stroke();

  ctx.fillStyle = "#1e293b";
  ctx.font = "bold 10px -apple-system, BlinkMacSystemFont, sans-serif";
  ctx.textAlign = "center";
  ctx.textBaseline = "middle";

  const title = node.label || "Document";
  if (title.length > 20) {
    const p1 = title.substring(0, 18);
    const p2 = title.substring(18, 36) + (title.length > 36 ? "…" : "");
    ctx.fillText(p1, x, y - 2);
    ctx.fillText(p2, x, y + 10);
  } else {
    ctx.fillText(title, x, y + 4);
  }

  ctx.restore();
}

function drawReferenceClaimBox(ctx, node, isSelected) {
  const w = node.width || 160;
  const h = node.height || 22;
  const x = node.x - w / 2;
  const y = node.y - h / 2;
  const r = 5;

  ctx.save();
  if (isSelected) {
    ctx.shadowColor = "#f59e0b";
    ctx.shadowBlur = 10;
  }

  ctx.beginPath();
  ctx.roundRect(x, y, w, h, r);
  ctx.fillStyle = isSelected ? "#fef3c7" : "#fffbeb";
  ctx.fill();
  ctx.strokeStyle = isSelected ? "#d97706" : "#f59e0b";
  ctx.lineWidth = isSelected ? 2.0 : 1.0;
  ctx.stroke();

  ctx.fillStyle = "#78350f";
  ctx.font = "9.5px -apple-system, BlinkMacSystemFont, sans-serif";
  ctx.textAlign = "center";
  ctx.textBaseline = "middle";

  let label = node.label || "";
  if (label.length > 34) {
    label = label.substring(0, 32) + "…";
  }
  ctx.fillText(label, node.x, node.y);

  ctx.restore();
}

function drawReferenceEntityNode(ctx, node, isSelected) {
  const r = node.radius || 9;
  const x = node.x;
  const y = node.y;

  ctx.save();
  if (isSelected) {
    ctx.shadowColor = "#0284c7";
    ctx.shadowBlur = 8;
  }

  ctx.beginPath();
  ctx.arc(x, y, r, 0, 2 * Math.PI);
  ctx.fillStyle = isSelected ? "#bae6fd" : "#e0f2fe";
  ctx.fill();
  ctx.strokeStyle = "#0284c7";
  ctx.lineWidth = isSelected ? 2.5 : 1.2;
  ctx.stroke();

  ctx.fillStyle = "#334155";
  ctx.font = "10px -apple-system, BlinkMacSystemFont, sans-serif";
  ctx.textAlign = "center";
  ctx.textBaseline = "middle";
  let lbl = node.label || "";
  if (lbl.length > 28) lbl = lbl.substring(0, 26) + "…";
  ctx.fillText(lbl, x, y - r - 7);

  ctx.restore();
}

// --- Canvas Navigation Controls ---
function panGraph(dx, dy) {
  transform.x += dx;
  transform.y += dy;
  renderGraph();
}

function zoomGraph(factor) {
  const cw = canvas.width || 900;
  const ch = canvas.height || 600;
  const prevK = transform.k;
  const nextK = Math.min(Math.max(prevK * factor, 0.15), 4.0);
  const ratio = nextK / prevK;
  transform.x = cw / 2 - (cw / 2 - transform.x) * ratio;
  transform.y = ch / 2 - (ch / 2 - transform.y) * ratio;
  transform.k = nextK;
  renderGraph();
}

function resetGraphView() {
  fitGraphToViewport();
}

// --- Mouse Events ---
function setupCanvasEvents() {
  canvas.addEventListener("mousedown", e => {
    const mouse = getCanvasMousePos(e);
    const clickedNode = findNodeAt(mouse.x, mouse.y);

    if (clickedNode) {
      isDragging = true;
      draggedNode = clickedNode;
      selectNode(clickedNode);
    } else {
      isDragging = true;
      draggedNode = null;
      dragStart = { x: e.clientX - transform.x, y: e.clientY - transform.y };
      closeInspector();
    }
  });

  window.addEventListener("mousemove", e => {
    if (!isDragging) return;
    if (draggedNode) {
      const mouse = getCanvasMousePos(e);
      draggedNode.x = mouse.x;
      draggedNode.y = mouse.y;
      renderGraph();
    } else {
      transform.x = e.clientX - dragStart.x;
      transform.y = e.clientY - dragStart.y;
      renderGraph();
    }
  });

  window.addEventListener("mouseup", () => {
    isDragging = false;
    draggedNode = null;
  });

  canvas.addEventListener("wheel", e => {
    e.preventDefault();
    const rect = canvas.getBoundingClientRect();
    const mx = e.clientX - rect.left;
    const my = e.clientY - rect.top;
    const zoomFactor = e.deltaY < 0 ? 1.12 : 0.89;
    const prevK = transform.k;
    const nextK = Math.min(Math.max(prevK * zoomFactor, 0.15), 4.0);
    const ratio = nextK / prevK;
    transform.x = mx - (mx - transform.x) * ratio;
    transform.y = my - (my - transform.y) * ratio;
    transform.k = nextK;
    renderGraph();
  });
}

function getCanvasMousePos(e) {
  const rect = canvas.getBoundingClientRect();
  return {
    x: (e.clientX - rect.left - transform.x) / transform.k,
    y: (e.clientY - rect.top - transform.y) / transform.k
  };
}

function findNodeAt(x, y) {
  for (let i = graphData.nodes.length - 1; i >= 0; i--) {
    const n = graphData.nodes[i];
    if (n.kind === "DOCUMENT") {
      const halfW = (n.width || 140) / 2;
      const halfH = (n.height || 80) / 2;
      if (x >= n.x - halfW && x <= n.x + halfW && y >= n.y - halfH && y <= n.y + halfH) return n;
    } else if (n.kind === "CLAIM") {
      const halfW = (n.width || 160) / 2;
      const halfH = (n.height || 22) / 2;
      if (x >= n.x - halfW && x <= n.x + halfW && y >= n.y - halfH && y <= n.y + halfH) return n;
    } else {
      const dx = n.x - x;
      const dy = n.y - y;
      if (Math.sqrt(dx * dx + dy * dy) <= (n.radius + 8)) return n;
    }
  }
  return null;
}

function selectNode(node) {
  selectedNode = node;
  renderGraph();

  const panel = document.getElementById("inspectorPanel");
  panel.classList.add("open");

  const badge = document.getElementById("inspectorKindBadge");
  badge.textContent = node.kind;
  badge.className = `badge ${node.kind === "DOCUMENT" ? "badge-doc" : node.kind === "CLAIM" ? "badge-claim" : "badge-entity"}`;

  document.getElementById("inspectorTitle").textContent = node.label;

  const metricsContainer = document.getElementById("inspectorMetrics");
  metricsContainer.innerHTML = "";

  if (node.kind === "DOCUMENT") {
    const docId = node.id.replace("doc_", "");
    const m = node.metrics || {};
    metricsContainer.innerHTML = `
      <div class="inspector-row"><span class="inspector-key">Type:</span><span class="inspector-val">Cylindrical Container</span></div>
      <div class="inspector-row"><span class="inspector-key">Format:</span><span class="inspector-val">${escapeHtml(node.type || "PDF")}</span></div>
      <div class="inspector-row"><span class="inspector-key">Status:</span><span class="inspector-val">${escapeHtml(m.status || "ANALYZED")}</span></div>
      <div class="inspector-row"><span class="inspector-key">Pages:</span><span class="inspector-val">${escapeHtml(m.pageCount || 1)}</span></div>
      <div class="inspector-row"><span class="inspector-key">Storage:</span><span class="inspector-val">MongoDB GridFS</span></div>
    `;
    document.getElementById("inspectorActions").innerHTML = `
      <a href="${API_BASE}/api/documents/${encodeURIComponent(docId)}/download" class="btn-blue" style="text-decoration: none; justify-content: center; width: 100%;">
        Download Original File
      </a>
    `;
  } else if (node.kind === "CLAIM") {
    const c = node.claimData || {};
    const objVal = c.objectValue && c.objectValue.raw ? c.objectValue.raw : null;
    metricsContainer.innerHTML = `
      <div class="inspector-row"><span class="inspector-key">Predicate:</span><span class="inspector-val">${escapeHtml(c.predicate || "N/A")}</span></div>
      ${objVal ? `<div class="inspector-row"><span class="inspector-key">Object Value:</span><span class="inspector-val">${escapeHtml(objVal)}</span></div>` : ""}
      <div class="inspector-row"><span class="inspector-key">Polarity:</span><span class="inspector-val">${escapeHtml(c.polarity || "POSITIVE")}</span></div>
      <div class="inspector-row"><span class="inspector-key">Confidence:</span><span class="inspector-val">${((c.confidence || 0.9) * 100).toFixed(0)}%</span></div>
      <div class="inspector-row"><span class="inspector-key">Time:</span><span class="inspector-val">${escapeHtml(c.time && c.time.start ? (c.time.raw || c.time.start) : "Unspecified")}</span></div>
      <div class="inspector-row"><span class="inspector-key">Evidence:</span><span class="inspector-val">${escapeHtml(c.evidenceStatus || "UNVERIFIED")}</span></div>
      <div class="inspector-row"><span class="inspector-key">Source:</span><span class="inspector-val">${escapeHtml(c.documentId || "Unavailable")}${c.chunkId ? ` · ${escapeHtml(c.chunkId)}` : ""}</span></div>
      <div class="inspector-row"><span class="inspector-key">Fragments:</span><span class="inspector-val">${escapeHtml((c.evidenceFragmentIds || []).join(", ") || "None verified")}</span></div>
    `;
    document.getElementById("inspectorActions").innerHTML = ``;
  } else {
    const m = node.metrics || {};
    const aliases = Array.isArray(m.aliases) && m.aliases.length > 0 ? m.aliases.join(", ") : "None";
    const entityConfidence = Number(m.avgConfidence);
    const confidenceText = Number.isFinite(entityConfidence) && entityConfidence > 0 && entityConfidence <= 1
      ? `${(entityConfidence * 100).toFixed(0)}%`
      : "Not recorded";
    metricsContainer.innerHTML = `
      <div class="inspector-row"><span class="inspector-key">Type:</span><span class="inspector-val">${escapeHtml(node.type || "OTHER")}</span></div>
      <div class="inspector-row"><span class="inspector-key">Degree:</span><span class="inspector-val">${m.degree ?? 0}</span></div>
      <div class="inspector-row"><span class="inspector-key">Mentions:</span><span class="inspector-val">${m.mentionCount ?? 0}</span></div>
      <div class="inspector-row"><span class="inspector-key">Documents:</span><span class="inspector-val">${m.documentCount ?? 0}</span></div>
      <div class="inspector-row"><span class="inspector-key">Aliases:</span><span class="inspector-val">${escapeHtml(aliases)}</span></div>
      <div class="inspector-row"><span class="inspector-key">Entity confidence:</span><span class="inspector-val">${confidenceText}</span></div>
      <div class="inspector-row"><span class="inspector-key">Meaning:</span><span class="inspector-val">Stored entity metric; it does not establish a relationship.</span></div>
    `;
    document.getElementById("inspectorActions").innerHTML = ``;
  }
}

function closeInspector() {
  selectedNode = null;
  document.getElementById("inspectorPanel").classList.remove("open");
  renderGraph();
}

// --- Tabs Loading Handlers ---

// 1. Conflicts Tab
async function loadConflictsTab() {
  const container = document.getElementById("conflictsListContainer");
  if (!activeProjectId) return;
  try {
    const [cfRes, clRes, docRes] = await Promise.all([
      fetch(`${API_BASE}/api/projects/${encodeURIComponent(activeProjectId)}/conflicts`),
      fetch(`${API_BASE}/api/projects/${encodeURIComponent(activeProjectId)}/claims`),
      fetch(`${API_BASE}/api/projects/${encodeURIComponent(activeProjectId)}/documents`)
    ]);
    const conflicts = await cfRes.json();
    const claims = await clRes.json();
    const docs = await docRes.json();

    const claimMap = new Map((Array.isArray(claims) ? claims : []).map(c => [c.id, c]));
    const docMap = new Map((Array.isArray(docs) ? docs : []).map(d => [d.id, d]));

    if (!Array.isArray(conflicts) || conflicts.length === 0) {
      container.innerHTML = `<div style="color: var(--text-muted); font-size: 0.85rem;">No open contradictions found.</div>`;
      return;
    }

    let html = `<div style="display: flex; flex-direction: column; gap: 0.75rem;">`;
    conflicts.forEach(cf => {
      const cA = claimMap.get(cf.claimAId);
      const cB = claimMap.get(cf.claimBId);
      const docA = cA && docMap.get(cA.documentId) ? docMap.get(cA.documentId).title : (cA ? cA.documentId : "");
      const docB = cB && docMap.get(cB.documentId) ? docMap.get(cB.documentId).title : (cB ? cB.documentId : "");
      const isClosed = cf.status === "RESOLVED" || cf.status === "DISMISSED";

      html += `
        <div style="background: ${isClosed ? "#f8fafc" : "#fffbeb"}; border: 1px solid ${isClosed ? "#cbd5e1" : "#fde68a"}; border-radius: 8px; padding: 1rem;">
          <div style="display: flex; justify-content: space-between; align-items: center; margin-bottom: 0.35rem; gap: 0.5rem;">
            <span style="font-weight: 700; color: ${isClosed ? "#475569" : "#b45309"}; font-size: 0.85rem;">${escapeHtml(cf.ruleId)} • ${escapeHtml(cf.severity)}</span>
            <span class="badge" style="background: ${isClosed ? "#e2e8f0" : "#fef3c7"}; color: ${isClosed ? "#334155" : "#92400e"}; border: 1px solid ${isClosed ? "#cbd5e1" : "#fde68a"};">${escapeHtml(cf.status)}</span>
          </div>
          <div style="font-size: 0.85rem; color: #1e293b; font-weight: 600; margin-bottom: 0.45rem;">${escapeHtml(cf.explanation)}</div>
          ${cA ? `<div style="font-size: 0.78rem; color: #334155; margin-bottom: 0.2rem;"><strong>Claim A</strong> (${escapeHtml(docA)}): “${escapeHtml(cA.text)}”</div>` : ""}
          ${cB ? `<div style="font-size: 0.78rem; color: #334155; margin-bottom: 0.35rem;"><strong>Claim B</strong> (${escapeHtml(docB)}): “${escapeHtml(cB.text)}”</div>` : ""}
          ${cf.benignNote ? `<div style="font-size: 0.75rem; color: #78350f; margin-bottom: 0.5rem;">Note: ${escapeHtml(cf.benignNote)}</div>` : ""}
          ${!isClosed ? `
            <div style="display: flex; gap: 0.45rem; margin-top: 0.5rem;">
              <button class="btn-minimal" style="font-size: 0.75rem; min-height: 28px; padding: 0.25rem 0.6rem;" onclick="updateConflictStatus('${escapeAttr(cf.id)}', 'RESOLVED')">Mark Resolved</button>
              <button class="btn-minimal" style="font-size: 0.75rem; min-height: 28px; padding: 0.25rem 0.6rem; color: #64748b;" onclick="updateConflictStatus('${escapeAttr(cf.id)}', 'DISMISSED')">Dismiss</button>
            </div>
          ` : ""}
        </div>
      `;
    });
    html += `</div>`;
    container.innerHTML = html;
  } catch (err) {
    console.error("Conflicts error:", err);
  }
}

async function updateConflictStatus(conflictId, status) {
  try {
    const res = await fetch(`${API_BASE}/api/conflicts/${encodeURIComponent(conflictId)}/status`, {
      method: "PATCH",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ status })
    });
    if (res.ok) {
      await loadConflictsTab();
      await loadEvidenceGraph(activeProjectId);
    }
  } catch (err) {
    console.error("Failed to update conflict status:", err);
  }
}

// 2. Timeline Tab (AVL Tree Chronology)
async function loadTimelineTab() {
  const container = document.getElementById("timelineContainer");
  if (!activeProjectId) return;
  try {
    const res = await fetch(`${API_BASE}/api/projects/${encodeURIComponent(activeProjectId)}/claims`);
    const claims = await res.json();
    const datedClaims = (Array.isArray(claims) ? claims : [])
      .filter(c => c.time && c.time.start)
      .sort((a, b) => a.time.start.localeCompare(b.time.start));

    if (datedClaims.length === 0) {
      container.innerHTML = `<div style="color: var(--text-muted); font-size: 0.85rem;">No dated timeline events extracted yet.</div>`;
      return;
    }

    let html = `<div style="display: flex; flex-direction: column; gap: 0.6rem;">`;
    datedClaims.forEach(dc => {
      const displayDate = dc.time.raw && dc.time.raw !== dc.time.start
        ? `${dc.time.start} (${dc.time.raw})`
        : dc.time.start;
      html += `
        <div style="display: flex; gap: 1rem; align-items: baseline; padding: 0.5rem 0; border-bottom: 1px solid #f1f5f9;">
          <span style="font-weight: 700; color: var(--primary-blue); font-size: 0.82rem; min-width: 140px;">${escapeHtml(displayDate)}</span>
          <span style="font-size: 0.85rem; color: #1e293b;">${escapeHtml(dc.text)}</span>
        </div>
      `;
    });
    html += `</div>`;
    container.innerHTML = html;
  } catch (err) {
    console.error("Timeline error:", err);
  }
}

// 3. Provenance Tab (GridFS Downloads & Chunks)
async function loadProvenanceTab() {
  const tbody = document.getElementById("provenanceTableBody");
  const viewer = document.getElementById("provenanceChunksViewer");
  if (viewer) viewer.style.display = "none";
  if (!activeProjectId) return;
  try {
    const res = await fetch(`${API_BASE}/api/projects/${encodeURIComponent(activeProjectId)}/documents`);
    const docs = await res.json();
    tbody.innerHTML = "";
    (Array.isArray(docs) ? docs : []).forEach(doc => {
      const tr = document.createElement("tr");
      const statusColor = doc.status === "FAILED" ? "#dc2626" : doc.status === "ANALYZED" ? "#16a34a" : "#d97706";
      const errorHint = doc.error ? `<div style="font-size: 0.72rem; color: #dc2626; margin-top: 0.2rem;">${escapeHtml(doc.error)}</div>` : "";
      tr.innerHTML = `
        <td style="font-weight: 600;">${escapeHtml(doc.title)}${errorHint}</td>
        <td><span class="badge badge-doc">${escapeHtml(doc.format)}</span></td>
        <td>${formatBytes(doc.sizeBytes)}</td>
        <td><span style="color: ${statusColor}; font-weight: 600;">${escapeHtml(doc.status)}</span></td>
        <td style="font-family: monospace; font-size: 0.75rem; color: var(--text-muted);">${doc.sha256 ? escapeHtml(doc.sha256.substring(0, 16)) + "…" : "N/A"}</td>
        <td style="display: flex; gap: 0.4rem; flex-wrap: wrap;">
          <button class="btn-minimal" style="min-height: 30px; padding: 0.25rem 0.6rem; font-size: 0.75rem;" onclick="viewDocumentChunks('${escapeAttr(doc.id)}', '${escapeAttr(doc.title)}')">Chunks</button>
          <a href="${API_BASE}/api/documents/${encodeURIComponent(doc.id)}/download" class="btn-minimal" style="text-decoration: none; min-height: 30px; padding: 0.25rem 0.6rem; font-size: 0.75rem;">Download</a>
          <button class="btn-minimal" style="min-height: 30px; padding: 0.25rem 0.6rem; font-size: 0.75rem; color: #dc2626;" onclick="deleteDocumentFromProvenance('${escapeAttr(doc.id)}')">Delete</button>
        </td>
      `;
      tbody.appendChild(tr);
    });
  } catch (err) {
    console.error("Provenance error:", err);
  }
}

async function viewDocumentChunks(docId, docTitle) {
  const viewer = document.getElementById("provenanceChunksViewer");
  if (!viewer) return;
  viewer.style.display = "block";
  viewer.innerHTML = `<div style="font-size: 0.82rem; color: var(--text-muted);">Loading chunks for ${escapeHtml(docTitle)}...</div>`;
  try {
    const res = await fetch(`${API_BASE}/api/documents/${encodeURIComponent(docId)}/chunks`);
    const chunks = await res.json();
    if (!Array.isArray(chunks) || chunks.length === 0) {
      viewer.innerHTML = `<div style="font-size: 0.82rem; color: var(--text-muted);">No extracted chunks stored for ${escapeHtml(docTitle)}.</div>`;
      return;
    }
    let html = `<div style="display:flex; justify-content:space-between; align-items:center; margin-bottom:0.6rem;">
      <strong style="font-size: 0.9rem;">Extracted Chunks: ${escapeHtml(docTitle)} (${chunks.length})</strong>
      <button class="btn-minimal" style="min-height: 26px; padding: 0.15rem 0.5rem; font-size: 0.75rem;" onclick="document.getElementById('provenanceChunksViewer').style.display='none'">Close</button>
    </div><div style="display:flex; flex-direction:column; gap:0.5rem; max-height: 320px; overflow-y: auto;">`;
    chunks.forEach(c => {
      const loc = c.location ? `Page ${c.location.page || 1}, Para ${c.location.paragraph || 1}` : "";
      html += `<div style="background:#f8fafc; border:1px solid var(--border-color); border-radius:6px; padding:0.65rem;">
        <div style="font-size:0.72rem; color:var(--text-muted); margin-bottom:0.25rem;">Chunk #${c.seq} • ${escapeHtml(c.kind)} • ${escapeHtml(loc)} • ${c.charCount} chars</div>
        <div style="font-size:0.8rem; color:#1e293b; white-space:pre-wrap;">${escapeHtml(c.text)}</div>
      </div>`;
    });
    html += `</div>`;
    viewer.innerHTML = html;
  } catch (err) {
    viewer.innerHTML = `<div style="color:#dc2626; font-size:0.82rem;">Failed to load chunks: ${escapeHtml(err.message)}</div>`;
  }
}

async function deleteDocumentFromProvenance(docId) {
  if (!confirm("Delete this document and its extracted chunks/claims?")) return;
  try {
    const res = await fetch(`${API_BASE}/api/documents/${encodeURIComponent(docId)}`, { method: "DELETE" });
    if (res.ok) {
      await loadProvenanceTab();
      await loadProjectDetails(activeProjectId);
    }
  } catch (err) {
    alert("Delete failed: " + err.message);
  }
}

// 4. Logic Lab Tab (Warshall Transitivity, Relations, Hasse)
async function loadLogicLabData() {
  if (!activeProjectId) return;
  try {
    const [tRes, rRes, hRes] = await Promise.all([
      fetch(`${API_BASE}/api/logic-lab/transitivity/${encodeURIComponent(activeProjectId)}`),
      fetch(`${API_BASE}/api/logic-lab/relations/${encodeURIComponent(activeProjectId)}`),
      fetch(`${API_BASE}/api/logic-lab/hasse/${encodeURIComponent(activeProjectId)}`)
    ]);
    renderTransitivityMatrix(await tRes.json());
    renderRelationProperties(await rRes.json());
    renderHasseDiagram(await hRes.json());
  } catch (err) {
    console.error("Logic Lab error:", err);
  }
}

function renderTransitivityMatrix(data) {
  const container = document.getElementById("transitivityMatrixContainer");
  if (!data || !data.nodeLabels || data.nodeLabels.length === 0) {
    container.innerHTML = `<div style="color: var(--text-muted); font-size: 0.85rem; padding: 1rem;">No entity relations found to construct matrix.</div>`;
    return;
  }
  const maxDim = 25;
  const total = data.nodeLabels.length;
  const shown = Math.min(total, maxDim);

  let html = total > maxDim
    ? `<div style="font-size:0.75rem; color:var(--text-muted); margin-bottom:0.4rem;">Showing first ${maxDim} of ${total} nodes in matrix preview.</div>`
    : "";
  html += `<table class="matrix-grid"><thead><tr><th>Node</th>`;
  for (let i = 0; i < shown; i++) {
    html += `<th>${escapeHtml(data.nodeLabels[i].substring(0, 10))}</th>`;
  }
  html += `</tr></thead><tbody>`;

  for (let i = 0; i < shown; i++) {
    const row = data.transitiveClosureMatrix[i] || [];
    html += `<tr><th>${escapeHtml(data.nodeLabels[i].substring(0, 10))}</th>`;
    for (let j = 0; j < shown; j++) {
      const val = row[j];
      const cls = val ? "val-1" : "val-0";
      html += `<td class="${cls}">${val ? 1 : 0}</td>`;
    }
    html += `</tr>`;
  }
  html += `</tbody></table>`;
  container.innerHTML = html;

  const inf = document.getElementById("inferredRelationsList");
  if (data.newlyInferredEdges && data.newlyInferredEdges.length > 0) {
    inf.innerHTML = `<div style="font-weight: 700; color: #0284c7; margin-bottom: 0.25rem;">Newly Inferred Transitive Links (${data.newlyInferredEdges.length}):</div>` +
      data.newlyInferredEdges.slice(0, 30).map(e => `<div>• <strong>${escapeHtml(e.from)}</strong> ➔ <strong>${escapeHtml(e.to)}</strong> <span style="color: var(--text-muted);">(${escapeHtml(e.reasoning)})</span></div>`).join("");
  } else {
    inf.innerHTML = `<div style="color: var(--text-muted); font-size: 0.8rem;">No indirect transitive closures discovered.</div>`;
  }
}

function renderRelationProperties(data) {
  const container = document.getElementById("relationPropertiesContainer");
  container.innerHTML = `
    <div style="display: flex; gap: 0.4rem; flex-wrap: wrap; margin-bottom: 0.5rem;">
      <span class="badge ${data.isReflexive ? 'badge-entity' : 'badge-claim'}">Reflexive: ${data.isReflexive}</span>
      <span class="badge ${data.isSymmetric ? 'badge-entity' : 'badge-claim'}">Symmetric: ${data.isSymmetric}</span>
      <span class="badge ${data.isAntisymmetric ? 'badge-entity' : 'badge-claim'}">Antisymmetric: ${data.isAntisymmetric}</span>
      <span class="badge ${data.isTransitive ? 'badge-entity' : 'badge-claim'}">Transitive: ${data.isTransitive}</span>
    </div>
    <div style="font-weight: 700; color: var(--primary-blue); font-size: 0.85rem; margin-bottom: 0.35rem;">
      Type: ${data.isEquivalenceRelation ? 'Equivalence Relation' : data.isPartialOrder ? 'Partial Order (Poset)' : 'General Binary Relation'}
    </div>
    <div style="color: var(--text-muted); font-size: 0.8rem;">
      ${(data.propertyDetails || []).map(d => `<div>• ${escapeHtml(d)}</div>`).join("")}
    </div>
  `;
}

function renderHasseDiagram(data) {
  const container = document.getElementById("hasseDiagramContainer");
  if (!data || !data.coveringEdges || data.coveringEdges.length === 0) {
    container.innerHTML = `<div style="color: var(--text-muted); font-size: 0.85rem;">No poset covering relations present.</div>`;
    return;
  }
  container.innerHTML = `
    <div style="font-weight: 600; font-size: 0.85rem; color: #1e293b; margin-bottom: 0.4rem;">Covering Relations (Transitive Reduction):</div>
    ${data.coveringEdges.slice(0, 40).map(e => `<div style="font-size: 0.8125rem; padding: 0.15rem 0;">${escapeHtml(e.from)} <span style="color: #2563eb;">⪯</span> ${escapeHtml(e.to)}</div>`).join("")}
  `;
}

// 5. Tautology & Combinatorics
async function testTautology() {
  const expr = document.getElementById("tautologyInput").value;
  try {
    const res = await fetch(`${API_BASE}/api/logic-lab/tautology`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ expression: expr })
    });
    const result = await res.json();

    const badge = document.getElementById("tautologyClassification");
    const color = result.classification === "TAUTOLOGY" ? "#16a34a" : result.classification === "CONTRADICTION" ? "#dc2626" : "#d97706";
    badge.innerHTML = `Classification: <span style="color: ${color};">${escapeHtml(result.classification)}</span> (${(result.satisfactionRatio * 100).toFixed(0)}% Satisfiable)`;

    let html = `<table class="clean-table" style="font-size: 0.75rem;"><thead><tr>`;
    result.variables.forEach(v => html += `<th>${escapeHtml(v)}</th>`);
    html += `<th>Result</th></tr></thead><tbody>`;

    result.truthAssignments.forEach((row, i) => {
      html += `<tr>`;
      result.variables.forEach(v => html += `<td>${row[v] ? 'T' : 'F'}</td>`);
      const val = result.results[i];
      html += `<td style="font-weight: 700; color: ${val ? '#16a34a' : '#dc2626'};">${val ? 'T' : 'F'}</td></tr>`;
    });
    html += `</tbody></table>`;
    document.getElementById("truthTableContainer").innerHTML = html;
  } catch (err) {
    console.error("Tautology error:", err);
  }
}

async function computeCombinatorics() {
  const rVal = parseInt(document.getElementById("combR").value, 10) || 2;
  const items = graphData.nodes.length > 0 ? graphData.nodes.slice(0, 25).map(n => n.label) : ["Doc1", "Doc2", "Doc3", "ClaimA", "ClaimB"];

  try {
    const res = await fetch(`${API_BASE}/api/logic-lab/combinatorics`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ items, r: rVal, sampleLimit: 12 })
    });
    const data = await res.json();
    document.getElementById("combinatoricsOutput").innerHTML = `
      <div style="font-weight: 700; color: #1e293b; font-size: 0.85rem; margin-bottom: 0.3rem;">
        Total Subsets: C(${data.n}, ${data.r}) = ${escapeHtml(data.combinationsCount)} | P(${data.n}, ${data.r}) = ${escapeHtml(data.permutationsCount)}
      </div>
      <div style="color: var(--text-muted); font-size: 0.75rem; margin-bottom: 0.2rem;">Sample Combinations of Size ${data.r}:</div>
      <div style="max-height: 100px; overflow-y: auto; background: #f8fafc; padding: 0.5rem; border-radius: 4px; font-size: 0.75rem; border: 1px solid var(--border-color);">
        ${(data.sampleCombinations || []).map(c => `<div>{ ${c.map(escapeHtml).join(", ")} }</div>`).join("")}
      </div>
    `;
  } catch (err) {
    console.error("Combinatorics error:", err);
  }
}

// 6. DBMS & SQL Reports
async function loadDbmsReports() {
  if (!activeProjectId) return;
  try {
    const res = await fetch(`${API_BASE}/api/dbms/reports/${encodeURIComponent(activeProjectId)}`);
    const data = await res.json();

    let entHtml = `<table class="clean-table"><thead><tr><th>Entity Type</th><th>Count</th><th>Avg Degree</th><th>Avg Confidence</th></tr></thead><tbody>`;
    (data.entityDistribution || []).forEach(r => {
      entHtml += `<tr><td><strong>${escapeHtml(r.entityType)}</strong></td><td>${r.count}</td><td>${r.avgDegree.toFixed(1)}</td><td>${(r.avgConfidence * 100).toFixed(1)}%</td></tr>`;
    });
    entHtml += `</tbody></table>`;
    document.getElementById("dbmsEntityReportContainer").innerHTML = entHtml;

    let docHtml = `<table class="clean-table"><thead><tr><th>Document</th><th>Format</th><th>Claims Count</th><th>Avg Claim Conf</th></tr></thead><tbody>`;
    (data.documentMetrics || []).forEach(r => {
      docHtml += `<tr><td>${escapeHtml(r.title)}</td><td><span class="badge badge-doc">${escapeHtml(r.format)}</span></td><td>${r.claimCount}</td><td>${(r.avgClaimConfidence * 100).toFixed(1)}%</td></tr>`;
    });
    docHtml += `</tbody></table>`;
    document.getElementById("dbmsDocReportContainer").innerHTML = docHtml;
  } catch (err) {
    console.error("DBMS error:", err);
  }
}

async function loadDbmsSchema() {
  try {
    const res = await fetch(`${API_BASE}/api/dbms/schema`);
    const schema = await res.text();
    document.getElementById("dbmsSchemaCode").textContent = schema;
  } catch (err) {
    console.error("Schema error:", err);
  }
}

function downloadSqlDump() {
  if (!activeProjectId) return;
  window.open(`${API_BASE}/api/dbms/dump/${encodeURIComponent(activeProjectId)}`, "_blank");
}

// --- Upload & Ingestion ("Research More!") ---
async function submitResearchMoreUpload() {
  const fileInput = document.getElementById("fileUploadInput");
  const userWeight = document.getElementById("uploadUserWeight").value || 0.85;
  const statusMsg = document.getElementById("uploadStatusMsg");

  if (!fileInput.files || fileInput.files.length === 0) {
    alert("Please select at least one document to upload.");
    return;
  }

  if (!activeProjectId) {
    alert("Please select or open a research project first.");
    return;
  }

  const submitBtn = document.getElementById("uploadSubmitBtn");
  submitBtn.textContent = "Uploading & Ingesting...";
  submitBtn.disabled = true;
  if (statusMsg) {
    statusMsg.style.display = "block";
    statusMsg.style.color = "#2563eb";
    statusMsg.textContent = "Storing files in MongoDB GridFS & executing extraction pipeline...";
  }

  try {
    const formData = new FormData();
    for (let f of fileInput.files) {
      formData.append("files", f);
    }
    formData.append("userWeight", userWeight);

    const upRes = await fetch(`${API_BASE}/api/projects/${encodeURIComponent(activeProjectId)}/documents/upload`, {
      method: "POST",
      body: formData
    });
    if (!upRes.ok) throw new Error("Upload to GridFS failed.");
    const uploadedDocs = await upRes.json();
    if (!Array.isArray(uploadedDocs) || uploadedDocs.length === 0) {
      throw new Error("No valid non-empty files were accepted for upload.");
    }

    const docIds = uploadedDocs.map(d => d.id);
    const runRes = await fetch(`${API_BASE}/api/projects/${encodeURIComponent(activeProjectId)}/research-more`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ documentIds: docIds })
    });
    if (!runRes.ok) throw new Error("Extraction pipeline execution failed.");
    const runData = await runRes.json();
    if (runData && runData.status === "FAILED") {
      throw new Error(runData.error || "Extraction pipeline run failed on backend.");
    }

    closeModal("researchMoreModal");
    fileInput.value = "";
    if (statusMsg) statusMsg.style.display = "none";

    await openProjectWorkspace(activeProjectId);
  } catch (err) {
    if (statusMsg) {
      statusMsg.style.display = "block";
      statusMsg.style.color = "#dc2626";
      statusMsg.textContent = "Ingestion failed: " + err.message;
    }
    alert("Upload failed: " + err.message);
  } finally {
    submitBtn.textContent = "Upload & Ingest";
    submitBtn.disabled = false;
  }
}

// Modals
function openNewProjectModal() { document.getElementById("newProjectModal").classList.add("open"); }
function openResearchMoreModal() {
  const statusMsg = document.getElementById("uploadStatusMsg");
  if (statusMsg) statusMsg.style.display = "none";
  document.getElementById("researchMoreModal").classList.add("open");
}
function closeModal(id) { document.getElementById(id).classList.remove("open"); }

async function submitCreateProject() {
  const nameInput = document.getElementById("newProjectName");
  const descInput = document.getElementById("newProjectDesc");
  const name = nameInput.value.trim();
  const desc = descInput.value.trim();
  if (!name) return alert("Project name is required.");

  try {
    const userId = currentUser ? currentUser.id : "user_default";
    const res = await fetch(`${API_BASE}/api/projects`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ name, description: desc, userId: userId, graphVersion: 1 })
    });
    if (!res.ok) {
      let errText = "Failed to create project on server.";
      try {
        const errJson = await res.json();
        if (errJson.message) errText = errJson.message;
      } catch (e) {}
      throw new Error(errText);
    }
    const created = await res.json();
    closeModal("newProjectModal");
    nameInput.value = "";
    descInput.value = "";
    activeProjectId = created.id;
    await openProjectWorkspace(created.id);
  } catch (err) {
    alert("Failed to create project: " + err.message);
  }
}

function formatBytes(bytes) {
  if (!bytes || bytes === 0) return "0 B";
  const k = 1024;
  const sizes = ["B", "KB", "MB", "GB"];
  const i = Math.floor(Math.log(bytes) / Math.log(k));
  return parseFloat((bytes / Math.pow(k, i)).toFixed(1)) + " " + sizes[i];
}
