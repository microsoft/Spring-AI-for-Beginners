// Spring AI Agent showcase: start a rebooking run, then approve or decline the
// offer when the run pauses for a person. Uses callPattern from pattern-demo.js.

let pendingRunId = null;

async function submitRebooking() {
    const message = document.getElementById('input').value.trim();
    if (!message) {
        alert('Please describe the disruption');
        return;
    }
    hideApproval();
    const data = await callPattern('showcase/rebook', { message: message });
    if (data && data.status === 'AWAITING_APPROVAL') {
        showApproval(data);
    }
}

async function decide(approved) {
    const runId = pendingRunId;
    if (!runId) return;
    const note = document.getElementById('approval-note').value.trim();
    hideApproval();
    // keepLogs: the resumed run continues the same trace in the live log
    await callPattern('showcase/rebook/' + encodeURIComponent(runId) + '/approval',
        { approved: approved, note: note }, { keepLogs: true });
}

function showApproval(data) {
    pendingRunId = data.runId;
    document.getElementById('approval-question').textContent = data.question;
    document.getElementById('approval-note').value = '';
    document.getElementById('approval').style.display = 'block';
}

function hideApproval() {
    pendingRunId = null;
    document.getElementById('approval').style.display = 'none';
}
