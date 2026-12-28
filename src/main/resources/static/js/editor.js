// The editor's saving behaviour: version refresh for queued saves, "Not saved" messages,
// and the leave-page warning. htmx itself is configured on the form in posts/editor.html.
(() => {
  const form = document.getElementById('post-form');
  if (!form) return;

  const errorBox = document.getElementById('save-error');
  const FIELDS = ['title', 'markdown', 'tags', 'excerpt'];

  let edits = 0; // number of edits made so far
  let savedEdits = 0; // number of edits the last good save included
  let leaving = false; // true while deleting: no warning
  let previewWanted = false; // Preview was pressed and no request has delivered it yet

  function showError(text) {
    errorBox.textContent = text;
    errorBox.hidden = false;
  }

  function clearError() {
    errorBox.hidden = true;
    errorBox.textContent = '';
  }

  form.addEventListener('input', () => {
    edits++;
  });

  // While a save runs, only the last request waiting is kept. Typing after pressing Preview
  // would replace the Preview request with an autosave, so the wish is remembered here.
  form.addEventListener('submit', (event) => {
    previewWanted = event.submitter?.value === 'preview';
  });

  // A title is one line: Enter does not add a line break, and does not submit either.
  form.elements.title.addEventListener('keydown', (event) => {
    if (event.key === 'Enter') event.preventDefault();
  });

  // htmx builds a request when it is triggered, not when it is sent. A queued save would carry
  // the old version, and the old text. Read both again just before sending.
  document.addEventListener('htmx:before:request', (event) => {
    const ctx = event.detail.ctx;
    if (ctx.sourceElement !== form) return;
    const body = ctx.request.body;
    for (const name of FIELDS) body.set(name, form.elements[name].value);
    body.set('version', form.elements.version.value);
    if (previewWanted) body.set('then', 'preview');
    ctx.sentEdits = edits;
  });

  document.addEventListener('htmx:after:request', (event) => {
    const ctx = event.detail.ctx;
    if (ctx.sourceElement !== form) return;
    const status = ctx.response.status;
    // Delivered, or the save failed and the writer stays here.
    if (status !== 200 || ctx.request.body.has('then')) previewWanted = false;
    if (status === 200) {
      savedEdits = Math.max(savedEdits, ctx.sentEdits ?? 0);
    }
    // 200, 409 and 422 are swapped into the status area, which says what happened.
    if (status === 200 || status === 409 || status === 422) clearError();
  });

  document.addEventListener('htmx:response:error', (event) => {
    const ctx = event.detail.ctx;
    if (ctx.sourceElement !== form) return;
    const status = ctx.response.status;
    if (status === 409 || status === 422) return;
    if (status === 401) {
      showError('Not saved: you are signed out. Copy your text before you sign in again.');
    } else if (status === 403) {
      // Signed in again in another tab: this page still has the old CSRF token.
      showError('Not saved: this page is out of date. Copy your text, then reload the page.');
    } else if (status === 404) {
      showError('Not saved: this post was deleted');
    } else {
      showError('Not saved. Your text is still here. Press Save to try again.');
    }
  });

  // No answer at all: no network, or the request was cut off.
  document.addEventListener('htmx:error', (event) => {
    const ctx = event.detail.ctx;
    if (!ctx || ctx.sourceElement !== form) return;
    previewWanted = false;
    showError('Not saved. Your text is still here. Check your connection and press Save.');
  });

  // The questions name the post as it is on screen now, not as it was when the page loaded.
  for (const [dialog, verb] of [['delete-post', 'Delete'], ['unpublish-post', 'Unpublish']]) {
    const question = document.getElementById(`${dialog}-title`);
    document.querySelector(`[commandfor="${dialog}"]`)?.addEventListener('click', () => {
      if (!question) return;
      const title = form.elements.title.value.trim() || 'Untitled';
      // Keep in step with PostController.dialogName.
      const characters = [...title]; // whole characters, so an emoji is never cut in half
      const name = characters.length > 80 ? `${characters.slice(0, 80).join('')}\u2026` : title;
      question.textContent = `${verb} \u201C${name}\u201D?`;
    });
  }

  // Deleting asks its own question. It must not also trigger the unsaved-text warning.
  const deleteForm = document.getElementById('delete-form');
  if (deleteForm) {
    deleteForm.addEventListener('submit', () => {
      leaving = true;
    });
  }

  window.addEventListener('beforeunload', (event) => {
    if (leaving || edits <= savedEdits) return;
    event.preventDefault();
    event.returnValue = '';
  });
})();
