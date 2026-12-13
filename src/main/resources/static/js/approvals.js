import { api, act, connect, element, notice, runLink } from './api.js';

async function load() {
  const approvals = await api('/approvals?status=pending');
  document.querySelector('#approvals').replaceChildren(...(approvals.length ? approvals.map(approval => {
    const row = element('article');
    const actions = element('div', undefined, 'actions');
    for (const verb of ['approve', 'reject']) {
      const button = element('button', verb === 'approve' ? 'Approve' : 'Reject', verb === 'reject' ? 'danger' : '');
      button.addEventListener('click', () => act(async () => {
        await api('/approvals/' + encodeURIComponent(approval.id) + '/' + verb, 'POST');
        await load();
        notice(verb === 'approve' ? 'Run resumed.' : 'Run cancelled.');
      }));
      actions.append(button);
    }
    row.append(element('p', approval.message), actions, runLink(approval.run_id, 'View run trace'));
    return row;
  }) : [element('p', 'No approvals are pending.')]));
}
document.querySelector('#refresh').addEventListener('click', () => act(load));
connect(load);
