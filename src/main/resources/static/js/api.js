const access = document.querySelector('#access');
const token = document.querySelector('#token');
token.value = sessionStorage.getItem('relay-token') || '';
let refresh = async () => {};

export function notice(message = '', error = false) {
  const element = document.querySelector('#notice');
  element.textContent = message;
  element.toggleAttribute('data-error', error);
}

export async function api(path, method = 'GET', body) {
  const headers = { Authorization: 'Bearer ' + (sessionStorage.getItem('relay-token') || '') };
  if (body !== undefined) headers['Content-Type'] = 'application/json';
  const response = await fetch(path, { method, headers, body: body === undefined ? undefined : JSON.stringify(body) });
  const data = await response.json();
  if (!response.ok) throw new Error(data.error?.message || 'Request failed (' + response.status + ')');
  return data;
}

export async function act(action) {
  try { await action(); } catch (error) { notice(error.message, true); }
}

export function connect(load) {
  refresh = load;
  if (token.value) act(refresh);
}

access.addEventListener('submit', event => {
  event.preventDefault();
  sessionStorage.setItem('relay-token', token.value.trim());
  notice();
  act(refresh);
});

export function element(tag, text, className) {
  const item = document.createElement(tag);
  if (text !== undefined) item.textContent = text;
  if (className) item.className = className;
  return item;
}

export function status(value) {
  const badge = element('span', value.replaceAll('_', ' '), 'status');
  badge.dataset.status = value;
  return badge;
}

export function runLink(id, label = id) {
  const link = element('a', label);
  link.href = '/runs.html?run=' + encodeURIComponent(id);
  return link;
}
