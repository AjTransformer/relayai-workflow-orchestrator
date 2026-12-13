import { api, connect } from './api.js';

connect(async () => {
  const [workflows, runs, approvals] = await Promise.all([api('/workflows'), api('/runs'), api('/approvals')]);
  document.querySelector('#workflowCount').textContent = workflows.length + ' definitions';
  document.querySelector('#runCount').textContent = runs.length + ' recent runs';
  document.querySelector('#approvalCount').textContent = approvals.length + ' pending decisions';
});
