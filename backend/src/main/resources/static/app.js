// Digital Evidence Graph & Logic Lab Application Script

let activeProjectId = null;
let graphData = { nodes: [], edges: [] };
let selectedNode = null;
let transform = { x: 0, y: 0, k: 1 };
let isDragging = false;
let draggedNode = null;
let dragStart = { x: 0, y: 0 };

const API_BASE = window.location.origin;

// Canvas Initialization
const canvas = document.getElementById("graphCanvas");
const ctx = canvas.getContext("2d");

function resizeCanvas() {
  const rect = canvas.parentElement.getBoundingClientRect();
  canvas.width = rect.width;
  canvas.height = rect.height;
  renderGraph();
}
window.addEventListener("resize", resizeCanvas);

// --- Initialization ---
document.addEventListener("DOMContentLoaded", () => {
  resizeCanvas();
  setupCanvasEvents();
  fetchProjects();
  loadDbmsSchema();
  testTautology();
});

// --- Tab Switching ---
function switchTab(tabId) {
  document.querySelectorAll(".tab-content").forEach(el => el.classList.remove("active"));
  document.querySelectorAll(".tab-btn").forEach(el => el.classList.remove("active"));
  document.getElementById(tabId).classList.add("active");

  const btnIndex = tabId === "graphTab" ? 0 : tabId === "logicLabTab" ? 1 : 2;
  document.querySelectorAll(".tab-btn")[btnIndex].classList.add("active");

  if (tabId === "graphTab") {
    resizeCanvas();
  } else if (tabId === "logicLabTab") {
    loadLogicLabData();
  } else if (tabId === "dbmsTab") {
    loadDbmsReports();
  }
}

// --- Project Management ---
async function fetchProjects() {
  try {
    const res = await fetch(`${API_BASE}/api/projects`);
    const projects = await res.json();
    const select = document.getElementById("projectSelect");
    select.innerHTML = "";

    if (projects.length === 0) {
      // Auto-create default sample project
      await createInitialSampleProject();
      return;
    }

    projects.forEach(p => {
      const opt = document.createElement("option");
      opt.value = p.id;
      opt.textContent = p.name;
      select.appendChild(opt);
    });

    if (!activeProjectId || !projects.some(p => p.id === activeProjectId)) {
      activeProjectId = projects[0].id;
    }
    select.value = activeProjectId;
    loadProjectDetails(activeProjectId);
  } catch (err) {
    console.error("Failed to fetch projects:", err);
  }
}

async function createInitialSampleProject() {
  try {
    const res = await fetch(`${API_BASE}/api/projects`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        name: "Project Apollo Investigation",
        description: "Cross-document inquiry into corporate disclosures and supplier contracts."
      })
    });
    const proj = await res.json();
    activeProjectId = proj.id;
    fetchProjects();
  } catch (err) {
    console.error("Failed to create sample project:", err);
  }
}

function onProjectChange() {
  activeProjectId = document.getElementById("projectSelect").value;
  loadProjectDetails(activeProjectId);
}

async function loadProjectDetails(projectId) {
  if (!projectId) return;
  try {
    // 1. Fetch Project Metadata & Stats
    const pRes = await fetch(`${API_BASE}/api/projects/${projectId}`);
    const proj = await pRes.json();
    if (proj.stats) {
      document.getElementById("statDocs").textContent = proj.stats.documents || 0;
      document.getElementById("statEntities").textContent = proj.stats.entities || 0;
      document.getElementById("statClaims").textContent = proj.stats.claims || 0;
      document.getElementById("statConflicts").textContent = proj.stats.conflicts || 0;
    }
    document.getElementById("graphVersionLabel").textContent = `v${proj.graphVersion || 1}`;

    // 2. Fetch Documents List
    const dRes = await fetch(`${API_BASE}/api/projects/${projectId}/documents`);
    const docs = await dRes.json();
    renderDocumentList(docs);

    // 3. Fetch Graph
    loadEvidenceGraph(projectId);
  } catch (err) {
    console.error("Error loading project:", err);
  }
}

function renderDocumentList(docs) {
  const container = document.getElementById("documentList");
  document.getElementById("docCountBadge").textContent = docs.length;
  container.innerHTML = "";

  if (docs.length === 0) {
    container.innerHTML = `<div style="color: var(--text-muted); font-size: 0.8rem; text-align: center; padding: 1rem;">No documents uploaded. Click 'Research More!' to add files.</div>`;
    return;
  }

  docs.forEach(doc => {
    const item = document.createElement("div");
    item.className = "doc-item";
    const badgeClass = doc.format === "PDF" ? "badge-pdf" : doc.format === "DOCX" ? "badge-docx" : doc.format === "IMAGE" ? "badge-image" : "badge-txt";
    item.innerHTML = `
      <div style="overflow: hidden; text-overflow: ellipsis; white-space: nowrap; max-width: 190px;">
        <div style="font-size: 0.85rem; font-weight: 600; color: #fff;">${doc.title}</div>
        <div style="font-size: 0.7rem; color: var(--text-muted);">${formatBytes(doc.sizeBytes)} • ${doc.status}</div>
      </div>
      <span class="doc-badge ${badgeClass}">${doc.format}</span>
    `;
    item.onclick = () => selectDocumentNode(doc);
    container.appendChild(item);
  });
}

function selectDocumentNode(doc) {
  const foundNode = graphData.nodes.find(n => n.id === "doc_" + doc.id);
  if (foundNode) {
    selectNode(foundNode);
    // Center view on node
    transform.x = canvas.width / 2 - foundNode.x * transform.k;
    transform.y = canvas.height / 2 - foundNode.y * transform.k;
    renderGraph();
  }
}

// --- Evidence Graph Loading & Simulation ---
async function loadEvidenceGraph(projectId) {
  try {
    const res = await fetch(`${API_BASE}/api/projects/${projectId}/graph`);
    const data = await res.json();
    
    // Position nodes using force-directed layout
    const width = canvas.width || 800;
    const height = canvas.height || 600;

    graphData.nodes = data.nodes.map((n, i) => {
      const angle = (i / data.nodes.length) * 2 * Math.PI;
      const radius = n.kind === "DOCUMENT" ? 180 : 280;
      return {
        ...n,
        x: width / 2 + Math.cos(angle) * radius + (Math.random() - 0.5) * 40,
        y: height / 2 + Math.sin(angle) * radius + (Math.random() - 0.5) * 40,
        vx: 0,
        vy: 0,
        radius: n.kind === "DOCUMENT" ? 36 : 22
      };
    });

    graphData.edges = data.edges;
    runPhysicsSimulation();
    renderGraph();
  } catch (err) {
    console.error("Failed to load evidence graph:", err);
  }
}

function runPhysicsSimulation() {
  const nodes = graphData.nodes;
  const edges = graphData.edges;
  const kRepulsion = 8000;
  const kSpring = 0.04;
  const damping = 0.85;

  for (let step = 0; step < 80; step++) {
    // Repulsion
    for (let i = 0; i < nodes.length; i++) {
      for (let j = i + 1; j < nodes.length; j++) {
        const dx = nodes[j].x - nodes[i].x;
        const dy = nodes[j].y - nodes[i].y;
        const dist = Math.sqrt(dx * dx + dy * dy) || 1;
        if (dist < 400) {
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
        const targetDist = 150;
        const force = (dist - targetDist) * kSpring;
        const fx = (dx / dist) * force;
        const fy = (dy / dist) * force;
        source.vx += fx;
        source.vy += fy;
        target.vx -= fx;
        target.vy -= fy;
      }
    });

    // Update positions
    nodes.forEach(n => {
      n.x += n.vx * damping;
      n.y += n.vy * damping;
      n.vx *= damping;
      n.vy *= damping;
    });
  }
}

// --- Canvas Rendering with 3D Cylindrical Document Containers ---
function renderGraph() {
  ctx.save();
  ctx.clearRect(0, 0, canvas.width, canvas.height);

  // Apply pan & zoom
  ctx.translate(transform.x, transform.y);
  ctx.scale(transform.k, transform.k);

  // Draw Edges
  graphData.edges.forEach(edge => {
    const source = graphData.nodes.find(n => n.id === edge.from);
    const target = graphData.nodes.find(n => n.id === edge.to);
    if (!source || !target) return;

    ctx.beginPath();
    ctx.moveTo(source.x, source.y);
    ctx.lineTo(target.x, target.y);
    ctx.strokeStyle = "rgba(100, 116, 139, 0.45)";
    ctx.lineWidth = 1.5;
    ctx.stroke();

    // Arrow
    const angle = Math.atan2(target.y - source.y, target.x - source.x);
    const arrowDist = target.radius + 6;
    const ax = target.x - Math.cos(angle) * arrowDist;
    const ay = target.y - Math.sin(angle) * arrowDist;

    ctx.save();
    ctx.translate(ax, ay);
    ctx.rotate(angle);
    ctx.fillStyle = "#64748b";
    ctx.beginPath();
    ctx.moveTo(0, 0);
    ctx.lineTo(-8, -4);
    ctx.lineTo(-8, 4);
    ctx.closePath();
    ctx.fill();
    ctx.restore();

    // Edge Label
    if (edge.label) {
      const midX = (source.x + target.x) / 2;
      const midY = (source.y + target.y) / 2;
      ctx.fillStyle = "rgba(17, 24, 39, 0.85)";
      ctx.fillRect(midX - 25, midY - 9, 50, 18);
      ctx.fillStyle = "#94a3b8";
      ctx.font = "9px sans-serif";
      ctx.textAlign = "center";
      ctx.textBaseline = "middle";
      ctx.fillText(edge.label, midX, midY);
    }
  });

  // Draw Nodes
  graphData.nodes.forEach(node => {
    const isSelected = selectedNode && selectedNode.id === node.id;

    if (node.kind === "DOCUMENT" || node.shape === "cylinder") {
      draw3DCylinderNode(ctx, node, isSelected);
    } else {
      drawEntityNode(ctx, node, isSelected);
    }
  });

  ctx.restore();
}

/**
 * Renders Document Nodes as 3D Cylindrical Containers (User Explicit Requirement)
 */
function draw3DCylinderNode(ctx, node, isSelected) {
  const w = 48;
  const h = 56;
  const rx = w / 2;
  const ry = 10;
  const x = node.x;
  const y = node.y;

  ctx.save();

  // Selection Glow
  if (isSelected) {
    ctx.shadowColor = "#38bdf8";
    ctx.shadowBlur = 18;
  }

  // 1. Cylinder Body (Gradient)
  const bodyGrad = ctx.createLinearGradient(x - rx, y, x + rx, y);
  bodyGrad.addColorStop(0, "#1e293b");
  bodyGrad.addColorStop(0.3, "#334155");
  bodyGrad.addColorStop(0.7, "#475569");
  bodyGrad.addColorStop(1, "#1e293b");

  ctx.fillStyle = bodyGrad;
  ctx.strokeStyle = isSelected ? "#38bdf8" : "#64748b";
  ctx.lineWidth = isSelected ? 2.5 : 1.5;

  ctx.beginPath();
  ctx.moveTo(x - rx, y - h / 2 + ry);
  ctx.lineTo(x - rx, y + h / 2 - ry);
  ctx.ellipse(x, y + h / 2 - ry, rx, ry, 0, Math.PI, 0, true);
  ctx.lineTo(x + rx, y - h / 2 + ry);
  ctx.closePath();
  ctx.fill();
  ctx.stroke();

  // 2. Cylinder Top Ellipse
  const topGrad = ctx.createLinearGradient(x - rx, y - h / 2, x + rx, y - h / 2);
  topGrad.addColorStop(0, "#475569");
  topGrad.addColorStop(0.5, "#64748b");
  topGrad.addColorStop(1, "#334155");

  ctx.fillStyle = topGrad;
  ctx.beginPath();
  ctx.ellipse(x, y - h / 2 + ry, rx, ry, 0, 0, 2 * Math.PI);
  ctx.fill();
  ctx.stroke();

  // 3. Document Format Icon & Title
  ctx.fillStyle = "#f8fafc";
  ctx.font = "bold 9px sans-serif";
  ctx.textAlign = "center";
  ctx.textBaseline = "middle";
  ctx.fillText(node.type || "DOC", x, y + 2);

  // Label Below
  ctx.fillStyle = "#cbd5e1";
  ctx.font = "10px sans-serif";
  const truncatedLabel = node.label.length > 16 ? node.label.substring(0, 14) + "…" : node.label;
  ctx.fillText(truncatedLabel, x, y + h / 2 + 12);

  ctx.restore();
}

/**
 * Renders Entity Nodes (Pills with vibrant type colors)
 */
function drawEntityNode(ctx, node, isSelected) {
  const r = node.radius || 22;
  const x = node.x;
  const y = node.y;

  // Color by type
  let color = "#3b82f6";
  if (node.type === "ORGANIZATION") color = "#10b981";
  else if (node.type === "PRODUCT") color = "#8b5cf6";
  else if (node.type === "LOCATION") color = "#f59e0b";
  else if (node.type === "DATE") color = "#f43f5e";

  ctx.save();

  if (isSelected) {
    ctx.shadowColor = color;
    ctx.shadowBlur = 16;
  }

  ctx.beginPath();
  ctx.arc(x, y, r, 0, 2 * Math.PI);
  ctx.fillStyle = "#111827";
  ctx.fill();
  ctx.lineWidth = isSelected ? 3 : 2;
  ctx.strokeStyle = color;
  ctx.stroke();

  // Inner icon dot
  ctx.beginPath();
  ctx.arc(x, y - 4, 5, 0, 2 * Math.PI);
  ctx.fillStyle = color;
  ctx.fill();

  // Node Label
  ctx.fillStyle = "#f3f4f6";
  ctx.font = "10px sans-serif";
  ctx.textAlign = "center";
  ctx.textBaseline = "middle";
  const truncatedLabel = node.label.length > 12 ? node.label.substring(0, 10) + "…" : node.label;
  ctx.fillText(truncatedLabel, x, y + 10);

  ctx.restore();
}

// --- Canvas Interactions (Pan, Zoom, Drag, Select) ---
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
    transform.k = Math.min(Math.max(transform.k * zoomFactor, 0.3), 3.0);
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
    const dx = n.x - x;
    const dy = n.y - y;
    return Math.sqrt(dx * dx + dy * dy) <= (n.radius + 10);
  });
}

function selectNode(node) {
  selectedNode = node;
  renderGraph();

  // Open Inspector
  const panel = document.getElementById("inspectorPanel");
  panel.classList.add("open");

  document.getElementById("inspectorKindBadge").textContent = `${node.kind} (${node.type || "GENERIC"})`;
  document.getElementById("inspectorTitle").textContent = node.label;

  const metricsContainer = document.getElementById("inspectorMetrics");
  metricsContainer.innerHTML = "";

  if (node.metrics) {
    Object.entries(node.metrics).forEach(([key, val]) => {
      const row = document.createElement("div");
      row.className = "metric-row";
      row.innerHTML = `<span class="metric-key">${key}:</span><span class="metric-val">${val}</span>`;
      metricsContainer.appendChild(row);
    });
  }

  const actions = document.getElementById("inspectorActions");
  actions.innerHTML = "";
  if (node.kind === "DOCUMENT") {
    const docId = node.id.replace("doc_", "");
    actions.innerHTML = `
      <a href="${API_BASE}/api/documents/${docId}/download" class="btn-primary" style="text-decoration: none; font-size: 0.8rem; text-align: center; width: 100%;">
        Download File from GridFS
      </a>
    `;
  } else if (node.kind === "ENTITY") {
    actions.innerHTML = `
      <button class="graph-btn" style="width: 100%; border-color: var(--accent-purple);" onclick="lockEntity('${node.id.replace("ent_", "")}')">
        Lock / Protect Entity (Manual)
      </button>
    `;
  }
}

function closeInspector() {
  selectedNode = null;
  document.getElementById("inspectorPanel").classList.remove("open");
  renderGraph();
}

function resetGraphView() {
  transform = { x: 0, y: 0, k: 1 };
  renderGraph();
}

// --- Pipeline Ingestion & "Research More!" ---
async function triggerProcess() {
  if (!activeProjectId) return;
  const btn = document.getElementById("processBtn");
  btn.textContent = "Processing Pipeline...";
  btn.disabled = true;

  try {
    const res = await fetch(`${API_BASE}/api/projects/${activeProjectId}/process`, { method: "POST" });
    const run = await res.json();
    console.log("Run finished:", run);
    await loadProjectDetails(activeProjectId);
  } catch (err) {
    console.error("Pipeline run failed:", err);
  } finally {
    btn.textContent = "Run Pipeline";
    btn.disabled = false;
  }
}

async function submitResearchMoreUpload() {
  const fileInput = document.getElementById("fileUploadInput");
  const userWeight = document.getElementById("uploadUserWeight").value || 0.85;

  if (!fileInput.files || fileInput.files.length === 0) {
    alert("Please select at least one file to upload.");
    return;
  }

  const submitBtn = document.getElementById("uploadSubmitBtn");
  submitBtn.textContent = "Uploading & Ingesting...";
  submitBtn.disabled = true;

  try {
    const formData = new FormData();
    for (let f of fileInput.files) {
      formData.append("files", f);
    }
    formData.append("userWeight", userWeight);

    // 1. Upload files to GridFS & create DocumentMetadata
    const upRes = await fetch(`${API_BASE}/api/projects/${activeProjectId}/documents/upload`, {
      method: "POST",
      body: formData
    });
    const uploadedDocs = await upRes.json();

    // 2. Run incremental "Research More!" pipeline
    const docIds = uploadedDocs.map(d => d.id);
    await fetch(`${API_BASE}/api/projects/${activeProjectId}/research-more`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ documentIds: docIds })
    });

    closeModal("researchMoreModal");
    fileInput.value = "";
    await loadProjectDetails(activeProjectId);
  } catch (err) {
    console.error("Research More! failed:", err);
    alert("Upload failed: " + err.message);
  } finally {
    submitBtn.textContent = "Upload & Ingest";
    submitBtn.disabled = false;
  }
}

// --- Logic Lab API Calls ---
async function loadLogicLabData() {
  if (!activeProjectId) return;
  try {
    // 1. Transitivity Matrix (Warshall's Algorithm)
    const tRes = await fetch(`${API_BASE}/api/logic-lab/transitivity/${activeProjectId}`);
    const tData = await tRes.json();
    renderTransitivityMatrix(tData);

    // 2. Relation Properties
    const rRes = await fetch(`${API_BASE}/api/logic-lab/relations/${activeProjectId}`);
    const rData = await rRes.json();
    renderRelationProperties(rData);

    // 3. Hasse Diagram
    const hRes = await fetch(`${API_BASE}/api/logic-lab/hasse/${activeProjectId}`);
    const hData = await hRes.json();
    renderHasseDiagram(hData);
  } catch (err) {
    console.error("Logic Lab data error:", err);
  }
}

function renderTransitivityMatrix(data) {
  const container = document.getElementById("transitivityMatrixContainer");
  if (!data || !data.nodeLabels || data.nodeLabels.length === 0) {
    container.innerHTML = `<div style="color: var(--text-muted); font-size: 0.8rem; padding: 1rem; text-align: center;">No extracted entity relations to build matrix. Ingest documents first!</div>`;
    return;
  }

  let html = `<table class="matrix-table"><thead><tr><th>Node</th>`;
  data.nodeLabels.forEach(l => html += `<th>${l.substring(0, 8)}</th>`);
  html += `</tr></thead><tbody>`;

  data.transitiveClosureMatrix.forEach((row, i) => {
    html += `<tr><th>${data.nodeLabels[i].substring(0, 8)}</th>`;
    row.forEach((val, j) => {
      const cls = val ? "matrix-val-1" : "matrix-val-0";
      html += `<td class="${cls}">${val ? 1 : 0}</td>`;
    });
    html += `</tr>`;
  });
  html += `</tbody></table>`;
  container.innerHTML = html;

  // Inferred edges list
  const inferredContainer = document.getElementById("inferredRelationsList");
  if (data.newlyInferredEdges && data.newlyInferredEdges.length > 0) {
    inferredContainer.innerHTML = `<div style="font-weight: 700; color: var(--accent-cyan); margin-bottom: 0.3rem;">Newly Inferred Transitive Links:</div>` +
      data.newlyInferredEdges.map(e => `<div>• <strong>${e.from}</strong> ➔ <strong>${e.to}</strong> <span style="color: var(--text-muted);">(${e.reasoning})</span></div>`).join("");
  } else {
    inferredContainer.innerHTML = `<div style="color: var(--text-muted);">No indirect transitive closures discovered.</div>`;
  }
}

function renderRelationProperties(data) {
  const container = document.getElementById("relationPropertiesContainer");
  container.innerHTML = `
    <div style="display: flex; gap: 0.4rem; flex-wrap: wrap;">
      <span class="doc-badge ${data.isReflexive ? 'badge-txt' : 'badge-pdf'}">Reflexive: ${data.isReflexive}</span>
      <span class="doc-badge ${data.isSymmetric ? 'badge-txt' : 'badge-pdf'}">Symmetric: ${data.isSymmetric}</span>
      <span class="doc-badge ${data.isAntisymmetric ? 'badge-txt' : 'badge-pdf'}">Antisymmetric: ${data.isAntisymmetric}</span>
      <span class="doc-badge ${data.isTransitive ? 'badge-txt' : 'badge-pdf'}">Transitive: ${data.isTransitive}</span>
    </div>
    <div style="margin-top: 0.5rem; font-weight: 600; color: ${data.isEquivalenceRelation ? '#34d399' : data.isPartialOrder ? '#60a5fa' : '#f59e0b'};">
      Classification: ${data.isEquivalenceRelation ? 'Equivalence Relation (Partitions Space)' : data.isPartialOrder ? 'Partial Order (Poset)' : 'Directed General Binary Relation'}
    </div>
    <div style="color: var(--text-muted); font-size: 0.8rem; margin-top: 0.3rem;">
      ${(data.propertyDetails || []).map(d => `<div>• ${d}</div>`).join("")}
    </div>
  `;
}

function renderHasseDiagram(data) {
  const container = document.getElementById("hasseDiagramContainer");
  if (!data || !data.coveringEdges || data.coveringEdges.length === 0) {
    container.innerHTML = `<div style="color: var(--text-muted); padding: 0.5rem;">No strict partial order coverings found.</div>`;
    return;
  }
  container.innerHTML = `
    <div style="font-weight: 600; margin-bottom: 0.4rem; color: #a78bfa;">Covering Relations (Transitive Reduction):</div>
    ${data.coveringEdges.map(e => `<div style="padding: 0.2rem 0;">${e.from} <span style="color: var(--accent-cyan);">⪯</span> ${e.to}</div>`).join("")}
  `;
}

// --- Tautology Checker & Combinatorics ---
async function testTautology() {
  const expr = document.getElementById("tautologyInput").value;
  try {
    const res = await fetch(`${API_BASE}/api/logic-lab/tautology`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ expression: expr })
    });
    const result = await res.json();
    
    const classBadge = document.getElementById("tautologyClassification");
    const color = result.classification === "TAUTOLOGY" ? "#34d399" : result.classification === "CONTRADICTION" ? "#f87171" : "#fbbf24";
    classBadge.innerHTML = `Classification: <span style="color: ${color};">${result.classification}</span> (Satisfaction: ${(result.satisfactionRatio * 100).toFixed(0)}%)`;

    // Render Truth Table
    let html = `<table class="matrix-table"><thead><tr>`;
    result.variables.forEach(v => html += `<th>${v}</th>`);
    html += `<th>Result</th></tr></thead><tbody>`;

    result.truthAssignments.forEach((row, i) => {
      html += `<tr>`;
      result.variables.forEach(v => html += `<td>${row[v] ? 'T' : 'F'}</td>`);
      const resVal = result.results[i];
      html += `<td style="font-weight: 700; color: ${resVal ? '#34d399' : '#f87171'};">${resVal ? 'T' : 'F'}</td></tr>`;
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
      body: JSON.stringify({ items, r: rVal, sampleLimit: 15 })
    });
    const data = await res.json();
    document.getElementById("combinatoricsOutput").innerHTML = `
      <div style="font-weight: 700; color: var(--accent-cyan); margin-bottom: 0.3rem;">
        Total Subsets: C(${data.n}, ${data.r}) = ${data.combinationsCount} | P(${data.n}, ${data.r}) = ${data.permutationsCount}
      </div>
      <div style="color: var(--text-muted); margin-bottom: 0.2rem;">Sample Combinations of Size ${data.r}:</div>
      <div style="max-height: 120px; overflow-y: auto; background: var(--bg-primary); padding: 0.5rem; border-radius: 0.375rem;">
        ${data.sampleCombinations.map(c => `<div>{ ${c.join(", ")} }</div>`).join("")}
      </div>
    `;
  } catch (err) {
    console.error("Combinatorics error:", err);
  }
}

// --- DBMS Module Reports & Schema ---
async function loadDbmsReports() {
  if (!activeProjectId) return;
  try {
    const res = await fetch(`${API_BASE}/api/dbms/reports/${activeProjectId}`);
    const data = await res.json();

    // Entity Distribution Table
    let entHtml = `<table class="matrix-table"><thead><tr><th>Entity Type</th><th>Count</th><th>Avg Degree</th><th>Avg Confidence</th></tr></thead><tbody>`;
    (data.entityDistribution || []).forEach(r => {
      entHtml += `<tr><td><strong>${r.entityType}</strong></td><td>${r.count}</td><td>${r.avgDegree.toFixed(1)}</td><td>${(r.avgConfidence * 100).toFixed(1)}%</td></tr>`;
    });
    entHtml += `</tbody></table>`;
    document.getElementById("dbmsEntityReportContainer").innerHTML = entHtml;

    // Document Metrics Table (Relational JOIN)
    let docHtml = `<table class="matrix-table"><thead><tr><th>Document</th><th>Format</th><th>Claims Count</th><th>Avg Claim Conf</th></tr></thead><tbody>`;
    (data.documentMetrics || []).forEach(r => {
      docHtml += `<tr><td>${r.title}</td><td><span class="doc-badge badge-txt">${r.format}</span></td><td>${r.claimCount}</td><td>${(r.avgClaimConfidence * 100).toFixed(1)}%</td></tr>`;
    });
    docHtml += `</tbody></table>`;
    document.getElementById("dbmsDocReportContainer").innerHTML = docHtml;
  } catch (err) {
    console.error("DBMS Reports error:", err);
  }
}

async function loadDbmsSchema() {
  try {
    const res = await fetch(`${API_BASE}/api/dbms/schema`);
    const schema = await res.text();
    document.getElementById("dbmsSchemaCode").textContent = schema;
  } catch (err) {
    console.error("Schema fetch error:", err);
  }
}

function downloadSqlDump() {
  if (!activeProjectId) return;
  window.open(`${API_BASE}/api/dbms/dump/${activeProjectId}`, "_blank");
}

// --- Modals ---
function openNewProjectModal() { document.getElementById("newProjectModal").classList.add("open"); }
function openResearchMoreModal() { document.getElementById("researchMoreModal").classList.add("open"); }
function closeModal(id) { document.getElementById(id).classList.remove("open"); }

async function submitCreateProject() {
  const name = document.getElementById("newProjectName").value;
  const desc = document.getElementById("newProjectDesc").value;
  if (!name.trim()) return alert("Project name is required.");

  try {
    const res = await fetch(`${API_BASE}/api/projects`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ name, description: desc })
    });
    const created = await res.json();
    closeModal("newProjectModal");
    activeProjectId = created.id;
    fetchProjects();
  } catch (err) {
    alert("Failed to create project: " + err.message);
  }
}

// Helpers
function formatBytes(bytes) {
  if (!bytes || bytes === 0) return "0 B";
  const k = 1024;
  const sizes = ["B", "KB", "MB", "GB"];
  const i = Math.floor(Math.log(bytes) / Math.log(k));
  return parseFloat((bytes / Math.pow(k, i)).toFixed(1)) + " " + sizes[i];
}
