import { api, act, connect, element, notice, status, runLink } from './api.js';

const id = new URLSearchParams(location.search).get('run');
const cancel = document.querySelector('#cancel');
async function load() {
  const rows = await api('/runs');
  const table = document.querySelector('#runs');
  table.replaceChildren(...rows.map(run => {
    const row = element('tr');
    const name = element('td');
    name.append(runLink(run.run_id, run.workflow_id), element('small', run.run_id));
    const state = element('td');
    state.append(status(run.status));
    row.append(name, state);
    return row;
  }));
  if (!rows.length) table.append(element('tr'));
  if (!rows.length) {
    const empty = table.lastElementChild;
    const cell = element('td', 'No runs yet.');
    cell.colSpan = 2;
    empty.append(cell);
  }
  if (!id) return;
  const run = await api('/runs/' + encodeURIComponent(id));
  document.querySelector('#runSummary').replaceChildren(element('span', run.workflow_id + ' · '),
    status(run.status), element('small', run.reason ? ' · ' + run.reason : ''));
  cancel.hidden = ['succeeded', 'failed', 'cancelled'].includes(run.status);
  document.querySelector('#trace').replaceChildren(...run.steps.map(step => {
    const details = element('details');
    const summary = element('summary', step.visit + '. ' + step.node_id + ' · attempt ' + step.attempt + ' ');
    summary.append(status(step.status));
    details.append(summary, element('pre', JSON.stringify(step, null, 2)));
    return details;
  }));
}
document.querySelector('#refresh').addEventListener('click', () => act(load));
cancel.addEventListener('click', () => act(async () => {
  await api('/runs/' + encodeURIComponent(id) + '/cancel', 'POST');
  await load();
  notice('Run cancelled.');
}));
connect(load);
