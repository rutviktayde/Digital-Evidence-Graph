// Digital Evidence Graph & Logic Lab Application Script (Verity Aesthetic)

let activeProjectId = null;
let graphData = { nodes: [], edges: [] };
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
    const res = await fetch(`${API_BASE}/api/projects?userId=${userId}`);
    let projects = await res.json();

    if (!Array.isArray(projects) || projects.length === 0) {
      grid.innerHTML = `
        <div class="empty-dashboard-card" style="grid-column: 1 / -1;">
          <div style="font-size: 2.5rem; margin-bottom: 0.75rem;">📂</div>
          <h3 style="font-size: 1.25rem; font-weight: 700; color: var(--text-main); margin-bottom: 0.5rem;">No Research Projects Yet</h3>
          <p style="font-size: 0.875rem; color: var(--text-muted); line-height: 1.5; margin-bottom: 1.5rem;">
            Create your first research project to ingest documents, extract claims with local Ollama, and visualize the evidence graph.
          </p>
          <button class="btn-blue" onclick="openNewProjectModal()">+ Create First Project</button>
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
          <span class="chip">📄 ${docs} docs</span>
          <span class="chip">📦 ${entities} entities</span>
          <span class="chip">🔗 ${claims} claims</span>
          ${conflicts > 0 ? `<span class="chip chip-conflict">⚠️ ${conflicts} contradictions</span>` : `<span class="chip" style="color: #10b981;">✓ 0 conflicts</span>`}
        </div>
        <div class="project-card-actions">
          <button class="btn-blue" style="flex: 1;" onclick="openProjectWorkspace('${p.id}')">Open Evidence Graph &rarr;</button>
          <button class="btn-minimal" onclick="openResearchMoreForProject('${p.id}')">Research More!</button>
          <button class="btn-minimal" style="color: #dc2626;" onclick="deleteProject('${p.id}')" title="Delete Project">&times;</button>
        </div>
      `;
      grid.appendChild(card);
    });
  } catch (err) {
    grid.innerHTML = `<div style="color: #dc2626; font-size: 0.875rem;">Failed to load projects: ${err.message}</div>`;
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
    const res = await fetch(`${API_BASE}/api/projects/${projectId}`, { method: "DELETE" });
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
  if (!text) return "";
  return text.replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;");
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
    // 1. Fetch Project Metadata & Stats
    const pRes = await fetch(`${API_BASE}/api/projects/${projectId}`);
    const proj = await pRes.json();
    document.getElementById("activeProjectTitle").textContent = proj.name || "Verity";
    if (proj.stats) {
      document.getElementById("statDocs").textContent = `${proj.stats.documents || 0} documents`;
      const totalNodes = (proj.stats.documents || 0) + (proj.stats.entities || 0) + (proj.stats.claims || 0);
      document.getElementById("statNodes").textContent = `${totalNodes} graph nodes`;
      document.getElementById("statConflicts").textContent = `${proj.stats.conflicts || 0} potential contradiction reports`;
    }

    // 2. Fetch Graph
    await loadEvidenceGraph(projectId);
  } catch (err) {
    console.error("Error loading project:", err);
  }
}

// --- Graph Construction & Physics Layout ---
async function loadEvidenceGraph(projectId) {
  try {
    const res = await fetch(`${API_BASE}/api/projects/${projectId}/graph`);
    const data = await res.json();
    
    // Also fetch claims to render amber claim boxes like reference image
    const claimsRes = await fetch(`${API_BASE}/api/projects/${projectId}/claims`);
    const claims = await claimsRes.json();

    const width = canvas.width || 900;
    const height = canvas.height || 600;

    let allNodes = [];

    // 1. Cylindrical Document Nodes
    const docNodes = data.nodes.filter(n => n.kind === "DOCUMENT");
    docNodes.forEach((n, idx) => {
      const angle = (idx / Math.max(1, docNodes.length)) * 2 * Math.PI;
      const radius = 220;
      allNodes.push({
        ...n,
        kind: "DOCUMENT",
        x: width / 2 + Math.cos(angle) * radius,
        y: height / 2 + Math.sin(angle) * radius,
        vx: 0,
        vy: 0,
        width: 140,
        height: 80
      });
    });

    // 2. Amber Claim Nodes (Matching Reference Image)
    claims.forEach((c, idx) => {
      const angle = (idx / Math.max(1, claims.length)) * 2 * Math.PI + 0.3;
      const radius = 120 + (idx % 3) * 60;
      allNodes.push({
        id: "claim_" + c.id,
        label: c.text,
        kind: "CLAIM",
        claimData: c,
        x: width / 2 + Math.cos(angle) * radius,
        y: height / 2 + Math.sin(angle) * radius,
        vx: 0,
        vy: 0,
        width: Math.min(220, Math.max(120, c.text.length * 6.5 + 20)),
        height: 24
      });
    });

    // 3. Circular Entity Nodes
    const entNodes = data.nodes.filter(n => n.kind === "ENTITY");
    entNodes.forEach((n, idx) => {
      const angle = (idx / Math.max(1, entNodes.length)) * 2 * Math.PI + 0.6;
      const radius = 300 + (idx % 2) * 50;
      allNodes.push({
        ...n,
        kind: "ENTITY",
        x: width / 2 + Math.cos(angle) * radius,
        y: height / 2 + Math.sin(angle) * radius,
        vx: 0,
        vy: 0,
        radius: 9
      });
    });

    graphData.nodes = allNodes;

    // Build edges linking claims to subjects/objects & documents
    let allEdges = [];
    claims.forEach(c => {
      if (c.subjectId) {
        allEdges.push({
          from: "claim_" + c.id,
          to: "ent_" + c.subjectId,
          label: "HasSubject"
        });
      }
      if (c.objectId) {
        allEdges.push({
          from: "claim_" + c.id,
          to: "ent_" + c.objectId,
          label: "HasObject"
        });
      }
      if (c.documentId) {
        allEdges.push({
          from: "claim_" + c.id,
          to: "doc_" + c.documentId,
          label: "Source"
        });
      }
    });

    // Add inter-entity relationship edges
    data.edges.forEach(e => {
      allEdges.push({
        from: e.from,
        to: e.to,
        label: `${e.label || "Related"} · ${e.evidenceStatus || "UNVERIFIED"}`,
        evidenceStatus: e.evidenceStatus || "UNVERIFIED",
        supportingClaimIds: e.supportingClaimIds || [],
        evidenceFragmentIds: e.evidenceFragmentIds || [],
        sourceDocumentIds: e.sourceDocumentIds || []
      });
    });

    graphData.edges = allEdges;

    runPhysicsSimulation();
    renderGraph();
  } catch (err) {
    console.error("Failed to load evidence graph:", err);
  }
}

function runPhysicsSimulation() {
  const nodes = graphData.nodes;
  const edges = graphData.edges;
  const kRepulsion = 7000;
  const kSpring = 0.035;
  const damping = 0.82;

  for (let step = 0; step < 90; step++) {
    // Repulsion
    for (let i = 0; i < nodes.length; i++) {
      for (let j = i + 1; j < nodes.length; j++) {
        const dx = nodes[j].x - nodes[i].x;
        const dy = nodes[j].y - nodes[i].y;
        const dist = Math.sqrt(dx * dx + dy * dy) || 1;
        if (dist < 350) {
          const force = kRepulsion / (dist * dist);
          const fx = (dx / dist) * force;
          const fy = (dy / dist) * force;
          nodes[i].vx -= fx;
          nodes[i].vy -= fy;
          nodes[j].vx += fx;
          nodes[j].vy += fy;
        }
      }
    }

    // Springs
    edges.forEach(edge => {
      const source = nodes.find(n => n.id === edge.from);
      const target = nodes.find(n => n.id === edge.to);
      if (source && target) {
        const dx = target.x - source.x;
        const dy = target.y - source.y;
        const dist = Math.sqrt(dx * dx + dy * dy) || 1;
        const targetDist = 130;
        const force = (dist - targetDist) * kSpring;
        const fx = (dx / dist) * force;
        const fy = (dy / dist) * force;
        source.vx += fx;
        source.vy += fy;
        target.vx -= fx;
        target.vy -= fy;
      }
    });

    // Positions update
    nodes.forEach(n => {
      n.x += n.vx * damping;
      n.y += n.vy * damping;
      n.vx *= damping;
      n.vy *= damping;
    });
  }
}

// --- Canvas Rendering (Matching Reference Image Perfectly) ---
function renderGraph() {
  if (!ctx) return;
  ctx.save();
  ctx.clearRect(0, 0, canvas.width, canvas.height);

  // Background grid dots (very subtle)
  ctx.fillStyle = "#f8fafc";
  ctx.fillRect(0, 0, canvas.width, canvas.height);

  if (graphData.nodes.length === 0) {
    ctx.restore();
    ctx.save();
    ctx.fillStyle = "#475569";
    ctx.font = "bold 14px -apple-system, BlinkMacSystemFont, sans-serif";
    ctx.textAlign = "center";
    ctx.textBaseline = "middle";
    ctx.fillText("No documents or entities in this project yet.", canvas.width / 2, canvas.height / 2 - 12);
    ctx.fillStyle = "#94a3b8";
    ctx.font = "12px -apple-system, BlinkMacSystemFont, sans-serif";
    ctx.fillText("Click '+ Research More!' above to upload your files & extract live evidence via Ollama.", canvas.width / 2, canvas.height / 2 + 14);
    ctx.restore();
    return;
  }

  ctx.translate(transform.x, transform.y);
  ctx.scale(transform.k, transform.k);

  // 1. Draw Edges
  graphData.edges.forEach(edge => {
    const source = graphData.nodes.find(n => n.id === edge.from);
    const target = graphData.nodes.find(n => n.id === edge.to);
    if (!source || !target) return;

    ctx.beginPath();
    ctx.moveTo(source.x, source.y);
    ctx.lineTo(target.x, target.y);
    const edgeColors = { VERIFIED: "#16a34a", UNVERIFIED: "#d97706", INFERRED: "#0284c7", CONTRADICTED: "#dc2626" };
    ctx.strokeStyle = edgeColors[edge.evidenceStatus] || "#cbd5e1";
    ctx.lineWidth = edge.evidenceStatus ? 1.8 : 1.0;
    ctx.stroke();

    // Subtle edge label (e.g. HasSubject, HasObject)
    if (edge.label && edge.label !== "Source") {
      const midX = (source.x + target.x) / 2;
      const midY = (source.y + target.y) / 2;
      ctx.fillStyle = "#64748b";
      ctx.font = "8px sans-serif";
      ctx.textAlign = "center";
      ctx.textBaseline = "middle";
      ctx.fillText(edge.label, midX, midY - 3);
    }
  });

  // 2. Draw Nodes (Documents, Claims, Entities)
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

/**
 * 3D Cylindrical Container matching the reference image:
 * Light bluish body with subtle shading, top ellipse, dark blue outline, centered label.
 */
function drawReferenceCylinder(ctx, node, isSelected) {
  const w = node.width || 140;
  const h = node.height || 80;
  const rx = w / 2;
  const ry = 14;
  const x = node.x;
  const y = node.y;

  ctx.save();

  // Highlight glow if selected
  if (isSelected) {
    ctx.shadowColor = "#3b82f6";
    ctx.shadowBlur = 12;
  }

  // Cylinder Body (Linear gradient for 3D metallic curvature)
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

  // Cylinder Top Ellipse
  const topGrad = ctx.createLinearGradient(x - rx, y - h / 2, x + rx, y - h / 2);
  topGrad.addColorStop(0, "#e2e8f0");
  topGrad.addColorStop(0.5, "#eff6ff");
  topGrad.addColorStop(1, "#dbeafe");

  ctx.fillStyle = topGrad;
  ctx.beginPath();
  ctx.ellipse(x, y - h / 2 + ry, rx, ry, 0, 0, 2 * Math.PI);
  ctx.fill();
  ctx.stroke();

  // Cylinder Label (Centered, Dark Bold Text)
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

/**
 * Claim Box matching the reference image:
 * Warm yellowish/amber pill box with orange border and dark amber text.
 */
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

  // Rounded rectangle
  ctx.beginPath();
  ctx.roundRect(x, y, w, h, r);
  ctx.fillStyle = isSelected ? "#fef3c7" : "#fffbeb";
  ctx.fill();
  ctx.strokeStyle = isSelected ? "#d97706" : "#f59e0b";
  ctx.lineWidth = isSelected ? 2.0 : 1.0;
  ctx.stroke();

  // Label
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

/**
 * Entity Node matching the reference image:
 * Small circular node with light blue fill and adjacent label.
 */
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

  // Text label positioned above or below circle
  ctx.fillStyle = "#334155";
  ctx.font = "10px -apple-system, BlinkMacSystemFont, sans-serif";
  ctx.textAlign = "center";
  ctx.textBaseline = "middle";
  ctx.fillText(node.label || "", x, y - r - 7);

  ctx.restore();
}

// --- Canvas Navigation Controls (Pan & Zoom Buttons) ---
function panGraph(dx, dy) {
  transform.x += dx;
  transform.y += dy;
  renderGraph();
}

function zoomGraph(factor) {
  transform.k = Math.min(Math.max(transform.k * factor, 0.25), 3.5);
  renderGraph();
}

function resetGraphView() {
  transform = { x: 0, y: 0, k: 1 };
  renderGraph();
}

// --- Mouse Events (Pan, Zoom, Select) ---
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
    const zoomFactor = e.deltaY < 0 ? 1.1 : 0.9;
    transform.k = Math.min(Math.max(transform.k * zoomFactor, 0.25), 3.5);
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
  return graphData.nodes.find(n => {
    if (n.kind === "DOCUMENT") {
      const halfW = (n.width || 140) / 2;
      const halfH = (n.height || 80) / 2;
      return x >= n.x - halfW && x <= n.x + halfW && y >= n.y - halfH && y <= n.y + halfH;
    } else if (n.kind === "CLAIM") {
      const halfW = (n.width || 160) / 2;
      const halfH = (n.height || 22) / 2;
      return x >= n.x - halfW && x <= n.x + halfW && y >= n.y - halfH && y <= n.y + halfH;
    } else {
      const dx = n.x - x;
      const dy = n.y - y;
      return Math.sqrt(dx * dx + dy * dy) <= (n.radius + 8);
    }
  });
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
    metricsContainer.innerHTML = `
      <div class="inspector-row"><span class="inspector-key">Type:</span><span class="inspector-val">Cylindrical Container</span></div>
      <div class="inspector-row"><span class="inspector-key">Format:</span><span class="inspector-val">${node.type || "PDF"}</span></div>
      <div class="inspector-row"><span class="inspector-key">Storage:</span><span class="inspector-val">MongoDB GridFS</span></div>
    `;
    document.getElementById("inspectorActions").innerHTML = `
      <a href="${API_BASE}/api/documents/${docId}/download" class="btn-blue" style="text-decoration: none; justify-content: center; width: 100%;">
        Download Original File
      </a>
    `;
  } else if (node.kind === "CLAIM") {
    const c = node.claimData || {};
    metricsContainer.innerHTML = `
      <div class="inspector-row"><span class="inspector-key">Predicate:</span><span class="inspector-val">${c.predicate || "N/A"}</span></div>
      <div class="inspector-row"><span class="inspector-key">Polarity:</span><span class="inspector-val">${c.polarity || "POSITIVE"}</span></div>
      <div class="inspector-row"><span class="inspector-key">Confidence:</span><span class="inspector-val">${((c.confidence || 0.9) * 100).toFixed(0)}%</span></div>
      <div class="inspector-row"><span class="inspector-key">Time:</span><span class="inspector-val">${c.time && c.time.start ? c.time.start : "Unspecified"}</span></div>
      <div class="inspector-row"><span class="inspector-key">Evidence:</span><span class="inspector-val">${c.evidenceStatus || "UNVERIFIED"}</span></div>
      <div class="inspector-row"><span class="inspector-key">Source:</span><span class="inspector-val">${c.documentId || "Unavailable"}${c.chunkId ? ` · ${c.chunkId}` : ""}</span></div>
      <div class="inspector-row"><span class="inspector-key">Fragments:</span><span class="inspector-val">${(c.evidenceFragmentIds || []).join(", ") || "None verified"}</span></div>
    `;
    document.getElementById("inspectorActions").innerHTML = ``;
  } else {
    const m = node.metrics || {};
    metricsContainer.innerHTML = `
      <div class="inspector-row"><span class="inspector-key">Type:</span><span class="inspector-val">${node.type || "OTHER"}</span></div>
      <div class="inspector-row"><span class="inspector-key">Degree:</span><span class="inspector-val">${m.degree || 1}</span></div>
      <div class="inspector-row"><span class="inspector-key">Mentions:</span><span class="inspector-val">${m.mentionCount || 1}</span></div>
      <div class="inspector-row"><span class="inspector-key">Confidence:</span><span class="inspector-val">${((m.avgConfidence || 0.9) * 100).toFixed(0)}%</span></div>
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
    const res = await fetch(`${API_BASE}/api/projects/${activeProjectId}/conflicts`);
    const conflicts = await res.json();
    if (conflicts.length === 0) {
      container.innerHTML = `<div style="color: var(--text-muted); font-size: 0.85rem;">No open contradictions found.</div>`;
      return;
    }
    let html = `<div style="display: flex; flex-direction: column; gap: 0.75rem;">`;
    conflicts.forEach(cf => {
      html += `
        <div style="background: #fffbeb; border: 1px solid #fde68a; border-radius: 8px; padding: 1rem;">
          <div style="display: flex; justify-content: space-between; align-items: center; margin-bottom: 0.35rem;">
            <span style="font-weight: 700; color: #b45309; font-size: 0.85rem;">${cf.ruleId} • ${cf.severity}</span>
            <span class="badge" style="background: #fef3c7; color: #92400e; border: 1px solid #fde68a;">${cf.status}</span>
          </div>
          <div style="font-size: 0.85rem; color: #1e293b; font-weight: 600; margin-bottom: 0.3rem;">${cf.explanation}</div>
          ${cf.benignNote ? `<div style="font-size: 0.75rem; color: #78350f;">Note: ${cf.benignNote}</div>` : ""}
        </div>
      `;
    });
    html += `</div>`;
    container.innerHTML = html;
  } catch (err) {
    console.error("Conflicts error:", err);
  }
}

// 2. Timeline Tab (AVL Tree Chronology)
async function loadTimelineTab() {
  const container = document.getElementById("timelineContainer");
  if (!activeProjectId) return;
  try {
    const res = await fetch(`${API_BASE}/api/projects/${activeProjectId}/claims`);
    const claims = await res.json();
    const datedClaims = claims.filter(c => c.time && c.time.start).sort((a, b) => a.time.start.localeCompare(b.time.start));

    if (datedClaims.length === 0) {
      container.innerHTML = `<div style="color: var(--text-muted); font-size: 0.85rem;">No dated timeline events extracted yet.</div>`;
      return;
    }

    let html = `<div style="display: flex; flex-direction: column; gap: 0.6rem;">`;
    datedClaims.forEach(dc => {
      html += `
        <div style="display: flex; gap: 1rem; align-items: center; padding: 0.5rem 0; border-bottom: 1px solid #f1f5f9;">
          <span style="font-weight: 700; color: var(--primary-blue); font-size: 0.85rem; width: 90px;">${dc.time.start}</span>
          <span style="font-size: 0.85rem; color: #1e293b;">${dc.text}</span>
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
  if (!activeProjectId) return;
  try {
    const res = await fetch(`${API_BASE}/api/projects/${activeProjectId}/documents`);
    const docs = await res.json();
    tbody.innerHTML = "";
    docs.forEach(doc => {
      const tr = document.createElement("tr");
      tr.innerHTML = `
        <td style="font-weight: 600;">${doc.title}</td>
        <td><span class="badge badge-doc">${doc.format}</span></td>
        <td>${formatBytes(doc.sizeBytes)}</td>
        <td><span style="color: #16a34a; font-weight: 600;">${doc.status}</span></td>
        <td style="font-family: monospace; font-size: 0.75rem; color: var(--text-muted);">${doc.sha256 ? doc.sha256.substring(0, 16) + "…" : "N/A"}</td>
        <td><a href="${API_BASE}/api/documents/${doc.id}/download" class="btn-minimal" style="text-decoration: none;">Download</a></td>
      `;
      tbody.appendChild(tr);
    });
  } catch (err) {
    console.error("Provenance error:", err);
  }
}

// 4. Logic Lab Tab (Warshall Transitivity, Relations, Hasse)
async function loadLogicLabData() {
  if (!activeProjectId) return;
  try {
    // Transitivity Closure
    const tRes = await fetch(`${API_BASE}/api/logic-lab/transitivity/${activeProjectId}`);
    const tData = await tRes.json();
    renderTransitivityMatrix(tData);

    // Relations
    const rRes = await fetch(`${API_BASE}/api/logic-lab/relations/${activeProjectId}`);
    const rData = await rRes.json();
    renderRelationProperties(rData);

    // Hasse
    const hRes = await fetch(`${API_BASE}/api/logic-lab/hasse/${activeProjectId}`);
    const hData = await hRes.json();
    renderHasseDiagram(hData);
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
  let html = `<table class="matrix-grid"><thead><tr><th>Node</th>`;
  data.nodeLabels.forEach(l => html += `<th>${l.substring(0, 10)}</th>`);
  html += `</tr></thead><tbody>`;

  data.transitiveClosureMatrix.forEach((row, i) => {
    html += `<tr><th>${data.nodeLabels[i].substring(0, 10)}</th>`;
    row.forEach((val, j) => {
      const cls = val ? "val-1" : "val-0";
      html += `<td class="${cls}">${val ? 1 : 0}</td>`;
    });
    html += `</tr>`;
  });
  html += `</tbody></table>`;
  container.innerHTML = html;

  const inf = document.getElementById("inferredRelationsList");
  if (data.newlyInferredEdges && data.newlyInferredEdges.length > 0) {
    inf.innerHTML = `<div style="font-weight: 700; color: #0284c7; margin-bottom: 0.25rem;">Newly Inferred Transitive Links:</div>` +
      data.newlyInferredEdges.map(e => `<div>• <strong>${e.from}</strong> ➔ <strong>${e.to}</strong> <span style="color: var(--text-muted);">(${e.reasoning})</span></div>`).join("");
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
      ${(data.propertyDetails || []).map(d => `<div>• ${d}</div>`).join("")}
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
    ${data.coveringEdges.map(e => `<div style="font-size: 0.8125rem; padding: 0.15rem 0;">${e.from} <span style="color: #2563eb;">⪯</span> ${e.to}</div>`).join("")}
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
    badge.innerHTML = `Classification: <span style="color: ${color};">${result.classification}</span> (${(result.satisfactionRatio * 100).toFixed(0)}% Satisfiable)`;

    let html = `<table class="clean-table" style="font-size: 0.75rem;"><thead><tr>`;
    result.variables.forEach(v => html += `<th>${v}</th>`);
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
  const items = graphData.nodes.length > 0 ? graphData.nodes.map(n => n.label) : ["Doc1", "Doc2", "Doc3", "ClaimA", "ClaimB"];

  try {
    const res = await fetch(`${API_BASE}/api/logic-lab/combinatorics`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ items, r: rVal, sampleLimit: 12 })
    });
    const data = await res.json();
    document.getElementById("combinatoricsOutput").innerHTML = `
      <div style="font-weight: 700; color: #1e293b; font-size: 0.85rem; margin-bottom: 0.3rem;">
        Total Subsets: C(${data.n}, ${data.r}) = ${data.combinationsCount} | P(${data.n}, ${data.r}) = ${data.permutationsCount}
      </div>
      <div style="color: var(--text-muted); font-size: 0.75rem; margin-bottom: 0.2rem;">Sample Combinations of Size ${data.r}:</div>
      <div style="max-height: 100px; overflow-y: auto; background: #f8fafc; padding: 0.5rem; border-radius: 4px; font-size: 0.75rem; border: 1px solid var(--border-color);">
        ${data.sampleCombinations.map(c => `<div>{ ${c.join(", ")} }</div>`).join("")}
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
    const res = await fetch(`${API_BASE}/api/dbms/reports/${activeProjectId}`);
    const data = await res.json();

    // Entity Distribution Table
    let entHtml = `<table class="clean-table"><thead><tr><th>Entity Type</th><th>Count</th><th>Avg Degree</th><th>Avg Confidence</th></tr></thead><tbody>`;
    (data.entityDistribution || []).forEach(r => {
      entHtml += `<tr><td><strong>${r.entityType}</strong></td><td>${r.count}</td><td>${r.avgDegree.toFixed(1)}</td><td>${(r.avgConfidence * 100).toFixed(1)}%</td></tr>`;
    });
    entHtml += `</tbody></table>`;
    document.getElementById("dbmsEntityReportContainer").innerHTML = entHtml;

    // Document Metrics Table
    let docHtml = `<table class="clean-table"><thead><tr><th>Document</th><th>Format</th><th>Claims Count</th><th>Avg Claim Conf</th></tr></thead><tbody>`;
    (data.documentMetrics || []).forEach(r => {
      docHtml += `<tr><td>${r.title}</td><td><span class="badge badge-doc">${r.format}</span></td><td>${r.claimCount}</td><td>${(r.avgClaimConfidence * 100).toFixed(1)}%</td></tr>`;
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
  window.open(`${API_BASE}/api/dbms/dump/${activeProjectId}`, "_blank");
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
    statusMsg.textContent = "Storing files in MongoDB GridFS & executing Ollama LLM extraction pipeline...";
  }

  try {
    const formData = new FormData();
    for (let f of fileInput.files) {
      formData.append("files", f);
    }
    formData.append("userWeight", userWeight);

    // 1. Upload to GridFS
    const upRes = await fetch(`${API_BASE}/api/projects/${activeProjectId}/documents/upload`, {
      method: "POST",
      body: formData
    });
    if (!upRes.ok) throw new Error("Upload to GridFS failed.");
    const uploadedDocs = await upRes.json();

    // 2. Incremental Run with LLM extraction
    const docIds = uploadedDocs.map(d => d.id);
    const runRes = await fetch(`${API_BASE}/api/projects/${activeProjectId}/research-more`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ documentIds: docIds })
    });
    if (!runRes.ok) throw new Error("Extraction pipeline execution failed.");

    closeModal("researchMoreModal");
    fileInput.value = "";
    if (statusMsg) statusMsg.style.display = "none";

    // Switch to Workspace and reload fresh evidence graph
    await openProjectWorkspace(activeProjectId);
  } catch (err) {
    alert("Upload failed: " + err.message);
  } finally {
    submitBtn.textContent = "Upload & Ingest";
    submitBtn.disabled = false;
    if (statusMsg) statusMsg.style.display = "none";
  }
}

// Modals
function openNewProjectModal() { document.getElementById("newProjectModal").classList.add("open"); }
function openResearchMoreModal() { document.getElementById("researchMoreModal").classList.add("open"); }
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
    // Immediately open newly created project workspace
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
