"use strict";
/* شتات — الواجهة. البيانات تأتي من الجسر Shatat (في التطبيق) أو من نموذج تجريبي عند المعاينة. */

const $ = (s, r = document) => r.querySelector(s);
const $$ = (s, r = document) => [...r.querySelectorAll(s)];
const esc = s => String(s ?? "").replace(/[&<>"']/g, c => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c]));

const MODES = {
  pass:   "تصل الإشعارات كما هي، ويجمعها شتات",
  gather: "تُرفع من الشريط وتبقى هنا وحدها",
  digest: "تُرفع، ويصلك إشعار واحد يعدّها",
  silent: "لا يمر إلا ما يصل من المستثنين",
};
const ORDER = ["pass", "gather", "digest", "silent"];
const STATES = [["on", "فعّال"], ["mute", "مكتوم"], ["off", "موقوف"]];
const TAG = { req: "طلب", photo: "صورة" };

const B = window.Shatat || mockBridge();
let S = { platforms: [], suggestions: [], vip: [] };
let F = [];
let filter = "all", platFilter = null, view = "inbox";
let replyOpen = null, pendingFeed = false;
const seen = new Set();
let firstPaint = true;

/* ---------- الوقت ---------- */
const rtf = new Intl.RelativeTimeFormat("ar", { numeric: "auto" });
const clock = new Intl.DateTimeFormat("ar", { hour: "numeric", minute: "2-digit" });
function ago(t) {
  const s = Math.round((Date.now() - t) / 1000);
  if (s < 45) return "الآن";
  if (s < 3600) return rtf.format(-Math.round(s / 60), "minute");
  if (s < 86400 && new Date(t).getDate() === new Date().getDate()) return clock.format(t);
  return new Intl.DateTimeFormat("ar", { weekday: "short", hour: "numeric", minute: "2-digit" }).format(t);
}

/* ---------- التحديث ---------- */
function load() {
  try { S = JSON.parse(B.state()); } catch (e) {}
  try { F = JSON.parse(B.feed()); } catch (e) {}
}
const FS = [0.85, 0.92, 1, 1.1, 1.2, 1.32, 1.45];
function applyFont() {
  const v = Number(S.fontScale) || 1;
  document.documentElement.style.setProperty("--fs", v);
  $("#fsVal").textContent = new Intl.NumberFormat("ar", { style: "percent" }).format(v);
}
function stepFont(d) {
  const cur = Number(S.fontScale) || 1;
  let k = FS.findIndex(x => Math.abs(x - cur) < 0.01); if (k < 0) k = 2;
  k = Math.max(0, Math.min(FS.length - 1, k + d));
  S.fontScale = FS[k]; B.setFontScale(String(FS[k])); B.haptic(); applyFont();
}
$("#fsUp").addEventListener("click", () => stepFont(1));
$("#fsDown").addEventListener("click", () => stepFont(-1));

function applyView() {
  const v = S.view === "merge" ? "merge" : "single";
  $$(".vmode button").forEach(b => b.setAttribute("aria-checked", b.dataset.v === v));
}
$$(".vmode").forEach(el => el.addEventListener("click", e => {
  const b = e.target.closest("button"); if (!b || b.dataset.v === S.view) return;
  S.view = b.dataset.v; B.setView(S.view); B.haptic(); applyView(); renderFeed(true);
  toast(S.view === "merge" ? "دمج: رسائل كل محادثة في بطاقة واحدة" : "انفراد: كل رسالة في بطاقة");
}));

function applyTheme() {
  const t = S.theme || "basma";
  document.body.dataset.theme = t;
  $$("#themes .theme").forEach(b => b.setAttribute("aria-checked", b.dataset.t === t));
}
$("#themes").addEventListener("click", e => {
  const b = e.target.closest(".theme"); if (!b || b.dataset.t === S.theme) return;
  S.theme = b.dataset.t; B.setTheme(S.theme); B.haptic(); applyTheme();
});

window.onShatat = function (resumed) {
  load(); applyTheme(); applyFont(); applyView();
  renderTop(); renderKey(); renderPlats();
  if (view === "plats") renderMyPlats();
  if (replyOpen) pendingFeed = true; else renderFeed();
  if (resumed && view === "inbox") setTimeout(() => B.markRead(), 1500);
};

/* ---------- الرأس والإذن ---------- */
function renderTop() {
  const live = $("#live");
  const on = S.granted && S.platforms.some(p => p.state !== "off");
  live.classList.toggle("on", !!on);
  $("#liveTxt").textContent = !S.granted ? "بلا إذن" : on ? "يستقبل" : "لا منصات";
  const acc = $("#access");
  acc.hidden = !!S.granted;
  const restricted = (B.sdk ? B.sdk() : 0) >= 33;
  $("#restrictHint").hidden = !restricted;
  $("#infoBtn").hidden = !restricted;
  const total = F.filter(i => !i.read).length;
  const badge = $("#badge");
  badge.hidden = !total;
  badge.textContent = total > 99 ? "99+" : total;
}

/* ---------- مفتاح الشتات ---------- */
function renderKey() {
  const i = Math.max(0, ORDER.indexOf(S.mode || "pass"));
  $("#knob").style.setProperty("--i", i);
  $$("#track button").forEach((b, k) => b.setAttribute("aria-checked", k === i));
  $("#keyDesc").textContent = MODES[ORDER[i]];
}
$("#track").addEventListener("click", e => {
  const b = e.target.closest("button[data-m]");
  if (!b || b.dataset.m === S.mode) return;
  S.mode = b.dataset.m;
  B.setMode(S.mode); B.haptic();
  const d = $("#keyDesc"); d.style.opacity = 0;
  setTimeout(() => { renderKey(); d.style.opacity = 1; }, 120);
  $("#knob").style.setProperty("--i", ORDER.indexOf(S.mode));
  $$("#track button").forEach(x => x.setAttribute("aria-checked", x === b));
  if (S.mode === "silent" && !S.vip.length) toast("أضف المستثنين من الإعدادات، وإلا فلن يمر شيء");
});

/* ---------- شريط المنصات في الصندوق ---------- */
function renderPlats() {
  const el = $("#plats");
  if (!S.platforms.length) { el.innerHTML = ""; el.hidden = true; return; }
  el.hidden = false;
  const all = `<button class="pchip ${platFilter ? "" : "on"}" data-p="">الكل</button>`;
  el.innerHTML = all + S.platforms.map(p => `
    <button class="pchip ${platFilter === p.pkg ? "on" : ""} ${p.state === "off" ? "dim" : ""}" data-p="${esc(p.pkg)}">
      ${p.icon ? `<img src="${p.icon}" alt="">` : ""}<span>${esc(p.name)}</span>${p.unread ? `<span class="n">${p.unread}</span>` : ""}
    </button>`).join("") + `<button class="pchip add" data-go="plats">+ منصة</button>`;
}
$("#plats").addEventListener("click", e => {
  const b = e.target.closest("button"); if (!b) return;
  if (b.dataset.go) return go(b.dataset.go);
  platFilter = b.dataset.p || null;
  renderPlats(); renderFeed(true);
});
$("#filters").addEventListener("click", e => {
  const b = e.target.closest("button"); if (!b) return;
  filter = b.dataset.f;
  $$("#filters button").forEach(x => x.classList.toggle("on", x === b));
  renderFeed(true);
});

/* ---------- الصندوق ---------- */
function iconOf(pkg) { const p = S.platforms.find(x => x.pkg === pkg); return p ? p.icon : ""; }

function renderFeed(instant) {
  pendingFeed = false;
  const el = $("#feed");
  let list = F;
  if (platFilter) list = list.filter(i => i.pkg === platFilter);
  if (filter !== "all") list = list.filter(i => i.kind === filter);

  if (!S.platforms.length) {
    el.innerHTML = emptyBox("لم تضف منصة بعد", "اختر المنصات التي يجمعها شتات: واتساب، إنستغرام، سناب، إيمو، إكس وغيرها.",
      `<button class="btn gold" data-go="plats">اختيار المنصات</button>`);
    return;
  }
  if (!list.length) {
    el.innerHTML = emptyBox(F.length ? "لا شيء في هذا التصنيف" : "الصندوق هادئ",
      F.length ? "اختر «الكل» لترى كل ما وصل." : "ما يصل من منصاتك سيظهر هنا فور وصوله.", "");
    return;
  }
  if (S.view === "merge") {
    el.innerHTML = groups(list).map(g => g.length > 1
      ? groupCard(g, !instant && !firstPaint && !seen.has(g[0].id))
      : card(g[0], !instant && !firstPaint && !seen.has(g[0].id))).join("");
  } else {
    el.innerHTML = list.map(i => card(i, !instant && !firstPaint && !seen.has(i.id))).join("");
  }
  list.forEach(i => seen.add(i.id));
  firstPaint = false;
}

function card(i, isNew) {
  const acts = [];
  if (i.reply >= 0 && !i.replied) acts.push(`<button class="b gold" data-a="reply">رد</button>`);
  (i.actions || []).slice(0, 3).forEach(a => acts.push(`<button class="b sky" data-a="act" data-i="${a.i}">${esc(a.t)}</button>`));
  acts.push(`<button class="b" data-a="open">فتح</button>`);
  if (i.title) acts.push(`<button class="b red" data-a="block" aria-label="حظر هنا في شتات">حظر هنا</button>`);
  return `<article class="card ${isNew ? "new" : ""} ${i.read ? "" : "unread"}" data-id="${i.id}">
    <img class="ic" src="${iconOf(i.pkg)}" alt="">
    <div class="body">
      <div class="meta"><b class="who">${esc(i.title || i.app)}</b>${i.read ? "" : `<i class="dot" aria-label="جديد"></i>`}<time>${ago(i.time)}</time><button class="x" data-a="dismiss" aria-label="إخفاء من الصندوق">×</button></div>
      <div class="sub"><span>${esc(i.app)}</span>${TAG[i.kind] ? `<span class="tag ${i.kind}">${TAG[i.kind]}</span>` : ""}</div>
      ${i.text ? `<p class="txt" dir="auto">${esc(i.text)}</p>` : ""}
      ${i.picture ? `<img class="pic" src="${i.picture}" alt="صورة مرفقة" loading="lazy">` : ""}
      ${i.replied ? `<div class="done">أُرسل ردك ✓</div>` : ""}
    </div>
    <div class="acts">${acts.join("")}</div>
  </article>`;
}

/* الدمج: رسائل المحادثة الواحدة (المنصة + الاسم) معًا، والمحادثة الأحدث أولًا */
function groups(list) {
  const map = new Map();
  list.forEach(i => {
    const k = i.pkg + "\u0001" + (i.title || i.app);
    if (!map.has(k)) map.set(k, []);
    map.get(k).push(i);               // القائمة مرتبة من الأحدث، فأول عنصر هو الأحدث
  });
  return [...map.values()].map(g => g.sort((a, b) => b.time - a.time)).sort((a, b) => b[0].time - a[0].time);
}
const KIND = { msg: "رسالة", photo: "صورة", req: "طلب", alert: "تنبيه" };
const opened = new Set();
function groupCard(g, isNew) {
  const last = g[0];
  const unread = g.some(x => !x.read);
  const older = g.slice(1).reverse();
  const showAll = opened.has(last.pkg + last.title);
  const hidden = showAll ? 0 : Math.max(0, older.length - 4);
  const lines = older.slice(hidden).concat([last]).map(m => `
      <li class="${m.read ? "" : "un"}">
        <div class="lm"><time>${ago(m.time)}</time><span class="k k-${m.kind}">${KIND[m.kind] || ""}</span>${m.replied ? `<span class="ok">✓ رددت</span>` : ""}</div>
        ${m.text ? `<p dir="auto">${esc(m.text)}</p>` : ""}
        ${m.picture ? `<img class="pic" src="${m.picture}" alt="صورة مرفقة" loading="lazy">` : ""}
      </li>`).join("");
  const c = card(last, isNew);
  return c
    .replace('<article class="card', `<article data-ids="${g.map(x => x.id).join(",")}" class="card grp${unread ? " unread" : ""}`)
    .replace(/<p class="txt"[\s\S]*?<\/p>\s*/, "")
    .replace(/<img class="pic"[^>]*>\s*/, "")
    .replace('<div class="sub">', `<div class="sub"><span class="cnt">${g.length} ${g.length <= 10 ? "رسائل" : "رسالة"}</span>`)
    .replace('</div>\n    <div class="acts">', `${hidden ? `<button class="more" data-a="more">عرض الأقدم (${hidden})</button>` : ""}<ol class="thread">${lines}</ol></div>\n    <div class="acts">`);
}

function emptyBox(title, text, extra) {
  return `<div class="empty"><svg viewBox="0 0 72 72"><path d="M14 40h14a8 8 0 0 0 16 0h14M18 22h36l4 18v18H14V40z"/><circle cx="36" cy="10" r="2.5"/><circle cx="24" cy="13" r="1.8"/><circle cx="48" cy="13" r="1.8"/></svg>
    <b>${title}</b><span>${text}</span>${extra ? `<div>${extra}</div>` : ""}</div>`;
}

$("#feed").addEventListener("click", e => {
  const go_ = e.target.closest("[data-go]"); if (go_) return go(go_.dataset.go);
  const b = e.target.closest("button[data-a]"); if (!b) return;
  const c = b.closest(".card"); const id = Number(c.dataset.id);
  const a = b.dataset.a;
  B.haptic();
  if (a === "open") { B.open(id); }
  else if (a === "act") {
    const r = B.action(id, Number(b.dataset.i));
    toast(r === "ok" ? "تم" : "انتهت صلاحية هذا الزر، افتح التطبيق نفسه");
  }
  else if (a === "dismiss") {
    const ids = (c.dataset.ids || String(id)).split(",").map(Number);
    c.classList.add("out");
    setTimeout(() => { ids.forEach(x => B.dismiss(x)); F = F.filter(x => !ids.includes(x.id)); renderFeed(true); renderTop(); }, 200);
  }
  else if (a === "more") {
    const it = F.find(x => x.id === id); if (it) { opened.add(it.pkg + it.title); renderFeed(true); }
  }
  else if (a === "reply") openReply(c, id);
  else if (a === "block") {
    const it = F.find(x => x.id === id); if (!it) return;
    const r = B.block(id); if (!r) return;
    const [pkg, name] = r.split("\n");
    $$(".card").forEach(x => { const o = F.find(f => f.id === Number(x.dataset.id)); if (o && o.pkg === pkg && o.title === name) x.classList.add("out"); });
    setTimeout(() => { load(); renderFeed(true); renderTop(); renderPlats(); }, 220);
    toast(`حُظر «${name}» في شتات`, "تراجع", () => { B.unblock(pkg, name); load(); renderBlocked(); });
  }
});

function openReply(c, id) {
  closeReply();
  replyOpen = id;
  const f = document.createElement("form");
  f.className = "reply";
  f.innerHTML = `<input dir="auto" placeholder="اكتب ردك" enterkeyhint="send" aria-label="الرد"><button type="submit">إرسال</button>`;
  c.appendChild(f);
  const inp = $("input", f); inp.focus();
  f.addEventListener("submit", ev => {
    ev.preventDefault();
    const t = inp.value.trim(); if (!t) return;
    const r = B.reply(id, t);
    if (r === "ok") { toast("أُرسل الرد"); closeReply(); load(); renderFeed(true); }
    else toast(r === "expired" ? "انتهت صلاحية الرد السريع، افتح المحادثة" : "تعذّر الإرسال، افتح المحادثة");
  });
}
function closeReply() {
  $$(".reply").forEach(x => x.remove());
  replyOpen = null;
  if (pendingFeed) renderFeed();
}

/* ---------- المنصات ---------- */
function renderMyPlats() {
  const el = $("#myPlats");
  el.innerHTML = S.platforms.length ? S.platforms.map(p => `
    <div class="prow" data-p="${esc(p.pkg)}">
      ${p.icon ? `<img src="${p.icon}" alt="">` : `<span class="ic"></span>`}
      <div class="nm">${esc(p.name)}${p.installed ? "" : `<small>غير مثبت الآن</small>`}</div>
      <button class="del" data-del aria-label="حذف ${esc(p.name)} من شتات">×</button>
      <div class="seg" role="radiogroup" aria-label="حالة ${esc(p.name)}">
        ${STATES.map(([s, t]) => `<button data-s="${s}" class="${p.state === s ? "on" : ""}" role="radio" aria-checked="${p.state === s}">${t}</button>`).join("")}
      </div>
    </div>`).join("")
    : `<p class="muted-note">لم تضف منصة بعد. اختر من التطبيقات المثبتة على هاتفك بالأسفل.</p>`;

  const sg = $("#sug");
  $("#sugTitle").hidden = !S.suggestions.length;
  sg.innerHTML = S.suggestions.map(p => `<button class="pchip" data-add="${esc(p.pkg)}">
      ${p.icon ? `<img src="${p.icon}" alt="">` : ""}<span>${esc(p.name)}</span><span class="pl">+</span></button>`).join("");
}
$("#myPlats").addEventListener("click", e => {
  const row = e.target.closest(".prow"); if (!row) return;
  const pkg = row.dataset.p;
  const s = e.target.closest("button[data-s]");
  if (s) { B.setPlatform(pkg, s.dataset.s); B.haptic(); refresh(); return; }
  if (e.target.closest("[data-del]")) {
    B.setPlatform(pkg, "remove"); B.haptic();
    toast("حُذفت من شتات، ولم يتغير شيء في التطبيق نفسه");
    refresh();
  }
});
$("#sug").addEventListener("click", e => {
  const b = e.target.closest("[data-add]"); if (!b) return;
  B.setPlatform(b.dataset.add, "on"); B.haptic();
  toast("أُضيفت، وما يصل منها الآن يدخل الصندوق");
  refresh();
});
function refresh() { load(); renderTop(); renderPlats(); renderMyPlats(); renderFeed(true); }

/* إضافة أي تطبيق آخر */
let apps = [];
$("#addOther").addEventListener("click", () => {
  openSheet();
  setTimeout(() => { try { apps = JSON.parse(B.launcherApps()); } catch (e) { apps = []; } drawApps(); }, 60);
});
$("#appSearch").addEventListener("input", drawApps);
function norm(s) { return String(s).toLowerCase().replace(/[أإآ]/g, "ا").replace(/ى/g, "ي").replace(/ة/g, "ه"); }
function drawApps() {
  const q = norm($("#appSearch").value.trim());
  const list = apps.filter(a => !q || norm(a.name).includes(q) || a.pkg.includes(q)).sort((a, b) => a.name.localeCompare(b.name, "ar"));
  $("#appList").innerHTML = list.length ? list.map(a => `
    <div class="prow pick" data-add="${esc(a.pkg)}" role="button" tabindex="0">
      ${a.icon ? `<img src="${a.icon}" alt="">` : ""}<div class="nm">${esc(a.name)}<small>${esc(a.pkg)}</small></div><span class="plus">+</span>
    </div>`).join("") : `<p class="muted-note">${apps.length ? "لا تطبيق بهذا الاسم" : "جارٍ جمع التطبيقات…"}</p>`;
}
$("#appList").addEventListener("click", e => {
  const r = e.target.closest("[data-add]"); if (!r) return;
  B.setPlatform(r.dataset.add, "on"); B.haptic();
  apps = apps.filter(a => a.pkg !== r.dataset.add);
  r.classList.add("card", "out");
  setTimeout(drawApps, 180);
  toast("أُضيف إلى شتات");
  refresh();
});
function openSheet() {
  const s = $("#sheet"); s.hidden = false; $("#appSearch").value = "";
  $("#appList").innerHTML = `<p class="muted-note">جارٍ جمع التطبيقات…</p>`;
  requestAnimationFrame(() => s.classList.add("on"));
}
function closeSheet() {
  const s = $("#sheet"); s.classList.remove("on");
  setTimeout(() => { s.hidden = true; }, 380);
}
$("#sheetClose").addEventListener("click", closeSheet);
$("#sheet").addEventListener("click", e => { if (e.target.id === "sheet") closeSheet(); });

/* ---------- الإعدادات ---------- */
function renderVip() {
  $("#vipList").innerHTML = S.vip.map((v, k) => `<span class="chip">${esc(v)}<button data-k="${k}" aria-label="حذف ${esc(v)}">×</button></span>`).join("");
}
$("#vipForm").addEventListener("submit", e => {
  e.preventDefault();
  const v = $("#vipIn").value.trim(); if (!v) return;
  if (!S.vip.includes(v)) S.vip.push(v);
  B.setVip(JSON.stringify(S.vip)); $("#vipIn").value = ""; renderVip();
});
$("#vipList").addEventListener("click", e => {
  const b = e.target.closest("button"); if (!b) return;
  S.vip.splice(Number(b.dataset.k), 1);
  B.setVip(JSON.stringify(S.vip)); renderVip();
});
/* الإفصاح والموافقة: لا يُفتح إذن الإشعارات قبل موافقة صريحة */
const POLICY = "https://taroot80-blip.github.io/Dar-alemaam-alsadig/shatat/privacy.html";
function askAccess() {
  if (S.consent) { B.openAccess(); return; }
  const c = $("#consent"); c.hidden = false; requestAnimationFrame(() => c.classList.add("on"));
}
function closeConsent() { const c = $("#consent"); c.classList.remove("on"); setTimeout(() => c.hidden = true, 300); }
$("#cYes").addEventListener("click", () => { S.consent = true; B.setConsent(true); closeConsent(); B.openAccess(); });
$("#cNo").addEventListener("click", () => { closeConsent(); toast("لا يعمل شتات دون هذا الإذن. تستطيع الموافقة متى شئت"); });
$("#cPolicy").addEventListener("click", () => B.openUrl ? B.openUrl(POLICY) : window.open(POLICY));
$("#grantBtn").addEventListener("click", askAccess);
$("#accessBtn2").addEventListener("click", askAccess);
$("#infoBtn").addEventListener("click", () => B.openAppInfo());
$("#clearBtn").addEventListener("click", () => {
  B.clearAll(); F = []; renderFeed(true); renderTop(); renderPlats();
  toast("فُرّغ الصندوق");
});

/* ---------- التنقل ---------- */
function go(v) {
  if (v === view) return;
  const order = ["inbox", "plats", "set"];
  const fwd = order.indexOf(v) > order.indexOf(view);
  const from = $("#v-" + view), to = $("#v-" + v);
  from.classList.remove("on"); from.classList.toggle("back", !fwd);
  to.classList.remove("back"); to.classList.add("on");
  view = v;
  $$("#tabs button").forEach(b => b.classList.toggle("on", b.dataset.v === v));
  if (v === "plats") renderMyPlats();
  if (v === "set") { renderVip(); renderBlocked(); }
  if (v === "inbox") setTimeout(() => B.markRead(), 1500);
}
$("#tabs").addEventListener("click", e => { const b = e.target.closest("button"); if (b) { B.haptic(); go(b.dataset.v); } });

window.shatatBack = function () {
  if (!$("#consent").hidden) { closeConsent(); return true; }
  if (!$("#sheet").hidden) { closeSheet(); return true; }
  if (replyOpen) { closeReply(); return true; }
  if (view !== "inbox") { go("inbox"); return true; }
  if (platFilter || filter !== "all") {
    platFilter = null; filter = "all";
    $$("#filters button").forEach(x => x.classList.toggle("on", x.dataset.f === "all"));
    renderPlats(); renderFeed(true); return true;
  }
  return false;
};

let tt, toastFn = null;
function toast(t, label, fn) {
  const el = $("#toast"); $("#toastTxt").textContent = t;
  const b = $("#toastAct"); b.hidden = !label; b.textContent = label || ""; toastFn = fn || null;
  el.classList.add("on"); el.style.pointerEvents = label ? "auto" : "none";
  clearTimeout(tt); tt = setTimeout(() => { el.classList.remove("on"); el.style.pointerEvents = "none"; }, label ? 4500 : 2400);
}
$("#toastAct").addEventListener("click", () => { const f = toastFn; toastFn = null; $("#toast").classList.remove("on"); if (f) { f(); toast("رُفع الحظر"); } });

function renderBlocked() {
  const list = S.blocked || [];
  $("#blockList").innerHTML = list.length ? list.map((b, k) => `<span class="chip">${esc(b.name)}<small class="ap">${esc(b.app || "")}</small><button data-k="${k}" aria-label="رفع الحظر عن ${esc(b.name)}">×</button></span>`).join("")
    : `<p class="muted-note">لا أحد محظور.</p>`;
}
$("#blockList").addEventListener("click", e => {
  const b = e.target.closest("button"); if (!b) return;
  const it = (S.blocked || [])[Number(b.dataset.k)]; if (!it) return;
  B.unblock(it.pkg, it.name); B.haptic(); load(); renderBlocked(); toast(`رُفع الحظر عن «${it.name}»`);
});

setInterval(() => { if (!replyOpen && view === "inbox") $$(".card time").forEach((t, k) => {
  const c = t.closest(".card"); const it = F.find(x => x.id === Number(c.dataset.id)); if (it) t.textContent = ago(it.time);
}); }, 30000);

window.onShatat();
if (!S.consent && !S.granted) setTimeout(askAccess, 600);

/* ---------- نموذج تجريبي للمعاينة خارج التطبيق ---------- */
function mockBridge() {
  const ic = c => "data:image/svg+xml," + encodeURIComponent(`<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 40 40'><rect width='40' height='40' rx='10' fill='${c}'/></svg>`);
  const now = Date.now();
  const st = { granted: false, consent: false, mode: "gather", theme: "basma", fontScale: 1, blocked: [], view: "merge", vip: ["أمي"],
    platforms: [
      { pkg: "com.whatsapp", name: "واتساب", icon: ic("#25D366"), state: "on", installed: true, unread: 3 },
      { pkg: "com.instagram.android", name: "إنستغرام", icon: ic("#E1306C"), state: "on", installed: true, unread: 1 },
      { pkg: "com.snapchat.android", name: "سناب شات", icon: ic("#FFFC00"), state: "mute", installed: true, unread: 1 },
      { pkg: "com.imo.android.imoim", name: "إيمو", icon: ic("#1E88E5"), state: "off", installed: true, unread: 0 },
    ],
    suggestions: [{ pkg: "org.telegram.messenger", name: "تليجرام", icon: ic("#29A9EB") }, { pkg: "com.twitter.android", name: "إكس", icon: ic("#111") }, { pkg: "com.facebook.katana", name: "فيسبوك", icon: ic("#1877F2") }] };
  let feed = [
    { id: 5, pkg: "com.whatsapp", app: "واتساب", title: "مجموعة عائلة المعاتيق", text: "أبو حسين: الرحلة يوم الخميس بعد صلاة العصر إن شاء الله، من يحتاج توصيلة يكتب اسمه هنا", kind: "msg", time: now - 60e3, read: false, reply: 0, actions: [{ i: 1, t: "تمييز كمقروءة" }, { i: 2, t: "كتم" }] },
    { id: 7, pkg: "com.whatsapp", app: "واتساب", title: "مجموعة عائلة المعاتيق", text: "أم حسين: نحن جاهزون، نحتاج مقعدين", kind: "msg", time: now - 30e3, read: false, reply: 0, actions: [{ i: 1, t: "تمييز كمقروءة" }, { i: 2, t: "كتم" }] },
    { id: 6, pkg: "com.whatsapp", app: "واتساب", title: "مجموعة عائلة المعاتيق", text: "عباس: صورة", kind: "photo", time: now - 45e3, read: false, reply: 0, actions: [],
      picture: "data:image/svg+xml," + encodeURIComponent("<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 320 120'><rect width='320' height='120' fill='#3a2a18'/><circle cx='160' cy='60' r='30' fill='#F2B632'/></svg>") },
    { id: 4, pkg: "com.instagram.android", app: "إنستغرام", title: "إنستغرام", text: "طلب متابعة جديد من hasan.alsammak", kind: "req", time: now - 9 * 60e3, read: false, reply: -1, actions: [{ i: 0, t: "تأكيد" }, { i: 1, t: "حذف" }] },
    { id: 3, pkg: "com.snapchat.android", app: "سناب شات", title: "عباس", text: "أرسل لك لقطة", kind: "photo", time: now - 40 * 60e3, read: false, reply: -1, actions: [],
      picture: "data:image/svg+xml," + encodeURIComponent("<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 320 160'><defs><linearGradient id='g' x2='0' y2='1'><stop offset='0' stop-color='#3a2a18'/><stop offset='1' stop-color='#14b8a6'/></linearGradient></defs><rect width='320' height='160' fill='url(#g)'/></svg>") },
    { id: 2, pkg: "com.whatsapp", app: "واتساب", title: "أمي", text: "متى ترجع؟", kind: "msg", time: now - 2 * 3600e3, read: true, reply: 0, replied: true, actions: [] },
    { id: 1, pkg: "com.whatsapp", app: "واتساب", title: "أ. حسن السمّاك", text: "اجتماع القسم غدًا في الحصة الثالثة.", kind: "msg", time: now - 5 * 3600e3, read: true, reply: 0, actions: [] },
  ];
  return {
    state: () => JSON.stringify(st), feed: () => JSON.stringify(feed), sdk: () => 35,
    setMode: m => st.mode = m, setTheme: t => st.theme = t, setFontScale: v => st.fontScale = Number(v), setView: v => st.view = v, setConsent: v => st.consent = v, openUrl() {}, setVip: j => st.vip = JSON.parse(j), haptic() {}, markRead() {}, open() {}, openAccess() {}, openAppInfo() {},
    setPlatform(p, s) {
      const x = st.platforms.find(q => q.pkg === p);
      if (s === "remove") st.platforms = st.platforms.filter(q => q.pkg !== p);
      else if (x) x.state = s;
      else { const g = st.suggestions.find(q => q.pkg === p) || { pkg: p, name: p, icon: ic("#555") }; st.suggestions = st.suggestions.filter(q => q.pkg !== p); st.platforms.push({ ...g, state: s, installed: true, unread: 0 }); }
    },
    block(id) { const it = feed.find(x => x.id === id); st.blocked.push({ pkg: it.pkg, name: it.title, app: it.app }); feed = feed.filter(x => !(x.pkg === it.pkg && x.title === it.title)); return it.pkg + "\n" + it.title; },
    unblock(p, n) { st.blocked = st.blocked.filter(b => !(b.pkg === p && b.name === n)); },
    reply: () => "ok", action: () => "ok", dismiss: id => feed = feed.filter(x => x.id !== id), clearAll: () => feed = [],
    launcherApps: () => JSON.stringify([{ pkg: "com.discord", name: "ديسكورد", icon: ic("#5865F2") }, { pkg: "com.viber.voip", name: "فايبر", icon: ic("#7360F2") }]),
  };
}
