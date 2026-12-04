// Turf Management System — frontend (served by Spring Boot from the same origin as the API)
'use strict';

const API = '/api';
const SPORT_ICONS = { FOOTBALL: 'fa-futbol', CRICKET: 'fa-baseball-bat-ball', TENNIS: 'fa-table-tennis-paddle-ball', BASKETBALL: 'fa-basketball' };
const CATEGORY_ICONS = { SPORTING_EQUIPMENT: 'fa-dumbbell', DRINKS: 'fa-bottle-water', ACCESSORIES: 'fa-bag-shopping' };
const TAX_RATE = 0.10;

const state = {
    turfs: [],
    selectedTurf: null,
    availability: null,
    startHour: null,
    equipment: [],
    category: 'ALL',
    cart: new Map(), // equipmentId -> { item, quantity }
    stomp: null,
    slotSubscription: null,
};

// ---------- helpers ----------
const $ = (sel) => document.querySelector(sel);
const money = (n) => '$' + Number(n).toFixed(2);
const pad = (h) => String(h).padStart(2, '0') + ':00';

/** Escape anything user- or server-provided before it goes into innerHTML. */
function esc(value) {
    return String(value ?? '').replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
}

class ApiError extends Error {
    constructor(problem, status) {
        super(problem?.detail || `Request failed (${status})`);
        this.status = status;
        this.errors = problem?.errors || {};
    }
}

async function api(path, options = {}) {
    const res = await fetch(API + path, {
        headers: options.body ? { 'Content-Type': 'application/json' } : {},
        ...options,
        body: options.body ? JSON.stringify(options.body) : undefined,
    });
    const isJson = (res.headers.get('content-type') || '').includes('json');
    const data = isJson ? await res.json() : null;
    if (!res.ok) throw new ApiError(data, res.status);
    return data;
}

function toast(message, kind = 'success') {
    const el = document.createElement('div');
    el.className = `toast align-items-center text-bg-${kind} border-0`;
    el.setAttribute('role', 'alert');
    el.innerHTML = `<div class="d-flex"><div class="toast-body">${esc(message)}</div>
        <button type="button" class="btn-close btn-close-white me-2 m-auto" data-bs-dismiss="toast" aria-label="Close"></button></div>`;
    $('#toasts').appendChild(el);
    const t = new bootstrap.Toast(el, { delay: 5000 });
    el.addEventListener('hidden.bs.toast', () => el.remove());
    t.show();
}

function showFieldErrors(form, errors) {
    form.querySelectorAll('.is-invalid').forEach((i) => i.classList.remove('is-invalid'));
    Object.entries(errors).forEach(([field, msg]) => {
        const feedback = form.querySelector(`.invalid-feedback[data-field="${field}"]`);
        if (feedback) {
            feedback.textContent = msg;
            feedback.previousElementSibling.classList.add('is-invalid');
        }
    });
}

function todayLocalIso() {
    const d = new Date();
    return new Date(d.getTime() - d.getTimezoneOffset() * 60000).toISOString().slice(0, 10);
}

// ---------- navigation ----------
function showSection(name) {
    document.querySelectorAll('.section').forEach((s) => (s.hidden = s.id !== name));
    document.querySelectorAll('.nav-link').forEach((l) => l.classList.toggle('active', l.dataset.section === name));
    if (name === 'booking' && state.turfs.length === 0) loadTurfs();
    if (name === 'shop') loadEquipment();
}

// ---------- booking ----------
async function loadTurfs() {
    try {
        state.turfs = await api('/turfs');
        $('#turfs-container').innerHTML = state.turfs.map((t) => `
            <div class="col-sm-6 col-lg-3">
              <div class="card turf-card h-100" role="button" tabindex="0" data-turf-id="${t.id}">
                <div class="card-body">
                  <div class="d-flex justify-content-between align-items-start">
                    <i class="fas ${SPORT_ICONS[t.sport] || 'fa-flag'} fa-2x text-success"></i>
                    <span class="badge bg-info text-dark">${esc(t.size)}</span>
                  </div>
                  <h5 class="card-title mt-3">${esc(t.name)}</h5>
                  <p class="card-text small text-muted">${esc(t.description)}</p>
                  <strong class="text-success">${money(t.pricePerHour)}/hour</strong>
                </div>
              </div>
            </div>`).join('');
    } catch (e) {
        toast('Could not load turfs: ' + e.message, 'danger');
    }
}

function selectTurf(id) {
    state.selectedTurf = state.turfs.find((t) => t.id === id);
    document.querySelectorAll('.turf-card').forEach((c) => c.classList.toggle('selected', Number(c.dataset.turfId) === id));
    $('#slots-title').textContent = state.selectedTurf.name;
    state.startHour = null;
    subscribeToSlots();
    loadAvailability();
}

async function loadAvailability() {
    if (!state.selectedTurf) return;
    const date = $('#booking-date').value;
    try {
        state.availability = await api(`/turfs/${state.selectedTurf.id}/availability?date=${encodeURIComponent(date)}`);
        if (state.startHour !== null && !fitsAt(state.startHour, selectedHours())) state.startHour = null;
        renderSlots();
    } catch (e) {
        toast(e.message, 'danger');
    }
}

function slotAt(hour) {
    return state.availability.slots.find((s) => s.hour === hour);
}

function fitsAt(start, hours) {
    for (let h = start; h < start + hours; h++) {
        const s = slotAt(h);
        if (!s || s.booked || s.past) return false;
    }
    return true;
}

function selectedHours() {
    return Number($('#hours').value) || 1;
}

function renderSlots() {
    const a = state.availability;
    const hours = selectedHours();
    $('#slots').innerHTML = a.slots.map((s) => {
        const chosen = state.startHour !== null && s.hour >= state.startHour && s.hour < state.startHour + hours;
        const cls = s.booked ? 'booked' : s.past ? 'past' : chosen ? 'chosen' : 'free';
        const disabled = s.booked || s.past ? 'disabled' : '';
        const label = s.booked ? 'booked' : s.past ? 'past' : 'free';
        return `<button type="button" class="slot ${cls}" data-hour="${s.hour}" ${disabled} aria-label="${pad(s.hour)} ${label}">${pad(s.hour)}</button>`;
    }).join('');
    renderSummary();
}

function renderSummary() {
    const t = state.selectedTurf;
    const ready = t && state.startHour !== null;
    $('#book-btn').disabled = !ready;
    if (!ready) {
        $('#booking-summary').textContent = t ? 'Pick a free start time.' : 'Choose a turf, a date and a start time.';
        return;
    }
    const hours = selectedHours();
    $('#booking-summary').innerHTML = `<strong>${esc(t.name)}</strong><br>
        ${esc($('#booking-date').value)}, ${pad(state.startHour)}–${pad(state.startHour + hours)}<br>
        ${hours} h × ${money(t.pricePerHour)} = <strong>${money(t.pricePerHour * hours)}</strong>`;
}

function fillHoursSelect(max = 4) {
    const current = selectedHours();
    $('#hours').innerHTML = Array.from({ length: max }, (_, i) => i + 1)
        .map((h) => `<option value="${h}" ${h === current ? 'selected' : ''}>${h} hour${h > 1 ? 's' : ''}</option>`).join('');
}

async function submitBooking(event) {
    event.preventDefault();
    const form = event.target;
    const body = {
        turfId: state.selectedTurf.id,
        customerName: $('#customerName').value.trim(),
        customerEmail: $('#customerEmail').value.trim(),
        customerPhone: $('#customerPhone').value.trim(),
        date: $('#booking-date').value,
        startHour: state.startHour,
        hours: selectedHours(),
    };
    $('#book-btn').disabled = true;
    try {
        const b = await api('/bookings', { method: 'POST', body });
        showFieldErrors(form, {});
        toast(`Booked! ${b.turfName}, ${pad(state.startHour)}–${pad(state.startHour + b.hours)}. Total ${money(b.totalAmount)}.`);
        $('#lookup-email').value = b.customerEmail;
        state.startHour = null;
        loadAvailability();
    } catch (e) {
        showFieldErrors(form, e.errors);
        toast(e.message, e.status === 409 ? 'warning' : 'danger');
        if (e.status === 409) {
            state.startHour = null;
            loadAvailability();
        }
    } finally {
        renderSummary();
    }
}

// ---------- shop ----------
async function loadEquipment() {
    try {
        state.equipment = await api('/equipment');
        renderEquipment();
    } catch (e) {
        toast('Could not load equipment: ' + e.message, 'danger');
    }
}

function renderEquipment() {
    const items = state.equipment.filter((e) => state.category === 'ALL' || e.category === state.category);
    $('#equipment-container').innerHTML = items.map((e) => `
        <div class="col-sm-6 col-xl-4">
          <div class="card equipment-card h-100">
            <div class="card-body d-flex flex-column">
              <i class="fas ${CATEGORY_ICONS[e.category] || 'fa-box'} fa-2x text-primary mb-2"></i>
              <h5 class="card-title">${esc(e.name)}</h5>
              <p class="card-text small text-muted">${esc(e.description)}</p>
              <div class="d-flex justify-content-between align-items-center mt-auto">
                <span class="equipment-price">${money(e.price)}</span>
                <span class="equipment-stock">${e.stock > 0 ? `${e.stock} in stock` : 'Sold out'}</span>
              </div>
              <button class="btn btn-success btn-sm mt-2" data-add="${e.id}" ${e.stock > 0 ? '' : 'disabled'}>
                <i class="fas fa-plus me-1"></i>Add to cart</button>
            </div>
          </div>
        </div>`).join('') || '<p class="text-muted">Nothing here.</p>';
}

function changeCart(id, delta) {
    const item = state.equipment.find((e) => e.id === id) || state.cart.get(id)?.item;
    const line = state.cart.get(id) || { item, quantity: 0 };
    line.quantity = Math.min(line.quantity + delta, item.stock, 20);
    if (line.quantity <= 0) state.cart.delete(id); else state.cart.set(id, line);
    renderCart();
}

function cartTotals() {
    const subtotal = [...state.cart.values()].reduce((sum, l) => sum + l.item.price * l.quantity, 0);
    const tax = Math.round(subtotal * TAX_RATE * 100) / 100;
    return { subtotal, tax, total: subtotal + tax };
}

function renderCart() {
    const lines = [...state.cart.values()];
    $('#cart-items').innerHTML = lines.length === 0 ? '<p class="text-muted">Your cart is empty</p>' : lines.map((l) => `
        <div class="cart-item">
          <div><div class="cart-item-name">${esc(l.item.name)}</div><div class="text-muted small">${money(l.item.price)} each</div></div>
          <div class="cart-item-quantity">
            <button class="quantity-btn" data-qty="${l.item.id}" data-delta="-1" aria-label="Remove one">−</button>
            <span>${l.quantity}</span>
            <button class="quantity-btn" data-qty="${l.item.id}" data-delta="1" aria-label="Add one">+</button>
          </div>
        </div>`).join('');
    const { subtotal, tax, total } = cartTotals();
    $('#cart-subtotal').textContent = money(subtotal);
    $('#cart-tax').textContent = money(tax);
    $('#cart-total').textContent = money(total);
    $('#checkout-btn').disabled = lines.length === 0;
}

function openCheckout() {
    const { subtotal, tax, total } = cartTotals();
    $('#order-summary').innerHTML = `<table class="table table-sm"><thead><tr><th>Item</th><th>Qty</th><th class="text-end">Amount</th></tr></thead><tbody>
        ${[...state.cart.values()].map((l) => `<tr><td>${esc(l.item.name)}</td><td>${l.quantity}</td><td class="text-end">${money(l.item.price * l.quantity)}</td></tr>`).join('')}
        </tbody><tfoot>
        <tr><td colspan="2">Subtotal</td><td class="text-end">${money(subtotal)}</td></tr>
        <tr><td colspan="2">Tax (10%)</td><td class="text-end">${money(tax)}</td></tr>
        <tr class="fw-bold"><td colspan="2">Total</td><td class="text-end">${money(total)}</td></tr></tfoot></table>`;
    bootstrap.Modal.getOrCreateInstance($('#checkoutModal')).show();
}

async function placeOrder() {
    const form = $('#checkout-form');
    const body = {
        customerName: $('#orderName').value.trim(),
        customerEmail: $('#orderEmail').value.trim(),
        customerPhone: $('#orderPhone').value.trim(),
        items: [...state.cart.values()].map((l) => ({ equipmentId: l.item.id, quantity: l.quantity })),
    };
    try {
        const o = await api('/orders', { method: 'POST', body });
        showFieldErrors(form, {});
        bootstrap.Modal.getInstance($('#checkoutModal')).hide();
        state.cart.clear();
        renderCart();
        form.reset();
        $('#lookup-email').value = o.customerEmail;
        toast(`Order placed. Total ${money(o.totalAmount)}, collect at the front desk.`);
        loadEquipment();
    } catch (e) {
        showFieldErrors(form, e.errors);
        toast(e.message, e.status === 409 ? 'warning' : 'danger');
        if (e.status === 409) loadEquipment();
    }
}

// ---------- my bookings & orders ----------
async function lookup(event) {
    event?.preventDefault();
    const email = $('#lookup-email').value.trim();
    if (!email) return;
    try {
        const q = encodeURIComponent(email);
        const [bookings, orders] = await Promise.all([api(`/bookings?email=${q}`), api(`/orders?email=${q}`)]);
        renderBookings(bookings);
        renderOrders(orders);
    } catch (e) {
        toast(e.message, 'danger');
    }
}

function renderBookings(bookings) {
    const now = new Date();
    $('#bookings-container').innerHTML = bookings.length === 0 ? '<p class="text-muted">No bookings for this email.</p>' : bookings.map((b) => {
        const start = new Date(b.startTime);
        const cancellable = b.status === 'CONFIRMED' && start > now;
        return `<div class="booking-item fade-in">
            <div class="d-flex justify-content-between">
              <h5>${esc(b.turfName)}</h5><span class="status-badge status-${esc(b.status.toLowerCase())}">${esc(b.status)}</span>
            </div>
            <div>${esc(b.startTime.slice(0, 10))}, ${esc(b.startTime.slice(11, 16))}–${esc(b.endTime.slice(11, 16))}</div>
            <div class="small text-muted">${b.hours} h × ${money(b.pricePerHour)} = <strong>${money(b.totalAmount)}</strong> · ref ${esc(b.id.slice(0, 8))}</div>
            ${cancellable ? `<button class="btn btn-sm btn-outline-danger mt-2" data-cancel-booking="${esc(b.id)}">Cancel</button>` : ''}
          </div>`;
    }).join('');
}

function renderOrders(orders) {
    $('#orders-container').innerHTML = orders.length === 0 ? '<p class="text-muted">No orders for this email.</p>' : orders.map((o) => `
        <div class="order-item fade-in">
          <div class="d-flex justify-content-between">
            <h5>${new Date(o.createdAt).toLocaleString()}</h5><span class="status-badge status-${esc(o.status.toLowerCase())}">${esc(o.status)}</span>
          </div>
          ${o.items.map((i) => `<div class="d-flex justify-content-between small"><span>${esc(i.equipmentName)} × ${i.quantity}</span><span>${money(i.lineTotal)}</span></div>`).join('')}
          <div class="d-flex justify-content-between small text-muted"><span>Tax</span><span>${money(o.tax)}</span></div>
          <div class="d-flex justify-content-between fw-bold"><span>Total</span><span>${money(o.totalAmount)}</span></div>
          ${o.status === 'PLACED' ? `<button class="btn btn-sm btn-outline-danger mt-2" data-cancel-order="${esc(o.id)}">Cancel order</button>` : ''}
        </div>`).join('');
}

async function cancel(kind, id) {
    if (!confirm(`Cancel this ${kind}?`)) return;
    try {
        await api(`/${kind === 'booking' ? 'bookings' : 'orders'}/${id}/cancel`, {
            method: 'POST', body: { customerEmail: $('#lookup-email').value.trim() },
        });
        toast(`${kind[0].toUpperCase() + kind.slice(1)} cancelled.`);
        lookup();
    } catch (e) {
        toast(e.message, 'danger');
    }
}

// ---------- real-time (STOMP over SockJS) ----------
function connectWebSocket() {
    const client = new StompJs.Client({
        webSocketFactory: () => new SockJS('/ws'),
        reconnectDelay: 5000,
    });
    client.onConnect = () => {
        setWsStatus(true);
        client.subscribe('/topic/activity', (msg) => addActivity(JSON.parse(msg.body)));
        state.slotSubscription = null;
        subscribeToSlots();
    };
    client.onWebSocketClose = () => setWsStatus(false);
    client.activate();
    state.stomp = client;
}

function subscribeToSlots() {
    if (!state.stomp?.connected || !state.selectedTurf) return;
    state.slotSubscription?.unsubscribe();
    state.slotSubscription = state.stomp.subscribe(`/topic/turfs/${state.selectedTurf.id}/slots`, (msg) => {
        const { date } = JSON.parse(msg.body);
        if (date === $('#booking-date').value) loadAvailability();
    });
}

function setWsStatus(connected) {
    const badge = $('#ws-status');
    badge.textContent = connected ? 'live' : 'offline';
    badge.className = 'badge ' + (connected ? 'bg-light text-success' : 'bg-secondary');
}

function addActivity({ message, at }) {
    const box = $('#realtime-updates');
    if (box.querySelector('p.text-muted')) box.innerHTML = '';
    const el = document.createElement('div');
    el.className = 'realtime-item new';
    el.innerHTML = `<div class="d-flex justify-content-between gap-2"><span><i class="fas fa-bell me-2"></i>${esc(message)}</span>
        <small class="text-muted text-nowrap">${new Date(at).toLocaleTimeString()}</small></div>`;
    box.prepend(el);
    [...box.querySelectorAll('.realtime-item')].slice(6).forEach((n) => n.remove());
    setTimeout(() => el.classList.remove('new'), 3000);
}

// ---------- wiring ----------
document.addEventListener('DOMContentLoaded', () => {
    const dateInput = $('#booking-date');
    dateInput.value = dateInput.min = todayLocalIso();
    fillHoursSelect();

    document.addEventListener('click', (e) => {
        const nav = e.target.closest('[data-section]');
        if (nav) { e.preventDefault(); showSection(nav.dataset.section); history.replaceState(null, '', '#' + nav.dataset.section); return; }
        const turf = e.target.closest('[data-turf-id]');
        if (turf) { selectTurf(Number(turf.dataset.turfId)); return; }
        const slot = e.target.closest('.slot');
        if (slot && !slot.disabled) {
            const hour = Number(slot.dataset.hour);
            if (!fitsAt(hour, selectedHours())) { toast('That duration runs into a booked or closed hour.', 'warning'); return; }
            state.startHour = hour; renderSlots(); return;
        }
        const add = e.target.closest('[data-add]');
        if (add) { changeCart(Number(add.dataset.add), 1); return; }
        const qty = e.target.closest('[data-qty]');
        if (qty) { changeCart(Number(qty.dataset.qty), Number(qty.dataset.delta)); return; }
        const cat = e.target.closest('[data-category]');
        if (cat) {
            state.category = cat.dataset.category;
            document.querySelectorAll('[data-category]').forEach((b) => b.classList.toggle('active', b === cat));
            renderEquipment(); return;
        }
        const cb = e.target.closest('[data-cancel-booking]');
        if (cb) { cancel('booking', cb.dataset.cancelBooking); return; }
        const co = e.target.closest('[data-cancel-order]');
        if (co) { cancel('order', co.dataset.cancelOrder); }
    });
    document.addEventListener('keydown', (e) => {
        if (e.key === 'Enter' && e.target.matches('[data-turf-id]')) selectTurf(Number(e.target.dataset.turfId));
    });

    dateInput.addEventListener('change', () => { state.startHour = null; loadAvailability(); });
    $('#hours').addEventListener('change', () => {
        if (state.startHour !== null && !fitsAt(state.startHour, selectedHours())) state.startHour = null;
        if (state.availability) renderSlots();
    });
    $('#booking-form').addEventListener('submit', submitBooking);
    $('#checkout-btn').addEventListener('click', openCheckout);
    $('#place-order-btn').addEventListener('click', placeOrder);
    $('#lookup-form').addEventListener('submit', lookup);

    connectWebSocket();
    const initial = location.hash.slice(1);
    showSection(['booking', 'shop', 'mine'].includes(initial) ? initial : 'home');
});
