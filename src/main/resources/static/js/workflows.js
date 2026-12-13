import { api, act, connect, element, notice, runLink } from './api.js';

const definition = document.querySelector('#definition');
const input = document.querySelector('#input');
const samples = document.querySelector('#sample');
const publish = document.querySelector('#publish');
const trigger = document.querySelector('#trigger');
let selected;
let fixtures = [];
const path = id => '/workflows/' + encodeURIComponent(id);
const starter = { id: 'wf_example', name: 'Example workflow', trigger: { type: 'manual' }, entry: 'hello',
  limits: { max_steps: 10 }, nodes: [{ id: 'hello', type: 'notify',
    params: { channel: 'chat', to: '#ops', message: 'Hello from RelayAI' }, next: null }] };

function show(workflow) {
  selected = workflow?.id;
  definition.value = JSON.stringify(workflow?.definition || starter, null, 2);
  document.querySelector('#editorTitle').textContent = workflow?.name || 'New draft';
  publish.disabled = !selected;
  trigger.disabled = !workflow?.runnable;
  input.value = '{}';
  samples.replaceChildren(new Option('Custom input', ''));
  fixtures.filter(sample => sample.workflow === selected).forEach(sample => samples.add(new Option(sample.id, sample.id)));
  document.querySelectorAll('#workflows button').forEach(button => button.setAttribute('aria-pressed', button.dataset.id === selected));
}

async function load() {
  const [workflows, payloads] = await Promise.all([api('/workflows'), api('/fixtures/payloads')]);
  fixtures = payloads;
  document.querySelector('#workflows').replaceChildren(...workflows.map(workflow => {
    const button = element('button', workflow.name);
    button.dataset.id = workflow.id;
    button.setAttribute('aria-pressed', workflow.id === selected);
    button.append(element('span', workflow.id + ' · ' + workflow.status));
    button.addEventListener('click', () => act(async () => { show(await api(path(workflow.id))); notice(); }));
    return button;
  }));
}
document.querySelector('#new').addEventListener('click', () => show());
samples.addEventListener('change', () => {
  const sample = fixtures.find(entry => entry.id === samples.value);
  if (sample) input.value = JSON.stringify(sample.body, null, 2);
});
document.querySelector('#save').addEventListener('click', () => act(async () => {
  const draft = JSON.parse(definition.value);
  const saved = await api(selected ? path(selected) : '/workflows', selected ? 'PUT' : 'POST', draft);
  show(await api(path(saved.id)));
  await load();
  notice('Draft saved.');
}));
publish.addEventListener('click', () => act(async () => {
  const draft = JSON.parse(definition.value);
  await api(path(selected), 'PUT', draft);
  await api(path(selected) + '/publish', 'POST');
  show(await api(path(selected)));
  await load();
  notice('Workflow published.');
}));
trigger.addEventListener('click', () => act(async () => {
  const result = await api(path(selected) + '/trigger', 'POST', { input: JSON.parse(input.value) });
  notice(selected === 'wf_expense_approval' ? 'Expense request submitted. ' : 'Run queued. ');
  document.querySelector('#notice').append(runLink(result.run_id, 'Open trace'));
}));

show();
connect(load);
