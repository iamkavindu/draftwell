// The editor's saving behaviour: version refresh for queued saves, "Not saved" messages,
// the leave-page warning, and adding images. htmx itself is configured on the form in posts/editor.html.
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

  // --- images ---

  const body = form.elements.markdown;
  const imageInput = document.getElementById('image-file');
  const imageStatus = document.getElementById('image-status');
  const imageError = document.getElementById('image-error');
  const IMAGE_BYTES_MAX = 5 * 1024 * 1024; // as in ImageCleaner

  let uploads = 0; // files waiting or on their way
  let queue = Promise.resolve();
  let bodyUsed = false; // before the first click there is no cursor, and an image goes to the end

  body.addEventListener('focus', () => {
    bodyUsed = true;
  });

  // Returns the id, or throws an Error with a message for the writer.
  async function upload(file) {
    if (file.size > IMAGE_BYTES_MAX) {
      throw new Error('The image is larger than 5 MB. Make it smaller and try again.');
    }
    const data = new FormData();
    data.set('file', file);
    let response;
    try {
      response = await fetch(imageInput.dataset.upload, {
        method: 'POST',
        body: data,
        headers: { 'X-CSRF-TOKEN': form.elements._csrf.value },
        redirect: 'manual',
      });
    } catch {
      throw new Error('Check your connection and try again.');
    }
    if (response.type === 'opaqueredirect') {
      throw new Error('You are signed out. Copy your text before you sign in again.');
    }
    if (response.status === 403) {
      throw new Error('This page is out of date. Copy your text, then reload the page.');
    }
    const answer = await response.json().catch(() => ({}));
    if (!response.ok || !answer.id) throw new Error(answer.detail ?? 'Try again.');
    return answer.id;
  }

  // Where to insert an image. Images added together stay in order, one after the other. Otherwise
  // it is the cursor, but never inside the description of another image, where it would not show.
  function imagePlace(previousId) {
    const text = body.value;
    const previous = previousId ? text.indexOf(`](media:${previousId})`) : -1;
    if (previous >= 0) return { at: text.indexOf(')', previous) + 1, afterImage: true };
    const at = bodyUsed ? body.selectionEnd : text.length;
    const lineBefore = text.slice(text.lastIndexOf('\n', at - 1) + 1, at);
    const openImage = lineBefore.replace(/!\[.*?\]\([^)]*\)/g, '').includes('![');
    const restOfImage = /^.*?\]\([^)\n]*\)/.exec(text.slice(at));
    if (openImage && restOfImage) return { at: at + restOfImage[0].length, afterImage: true };
    return { at, afterImage: false };
  }

  // Puts the cursor between the brackets for the description. With keepCursor, the cursor and the
  // focus stay where the writer has them.
  function insertImage(id, previousId, keepCursor) {
    const { at, afterImage } = imagePlace(previousId);
    const markdown = `${afterImage ? '\n\n' : ''}![](media:${id})`;
    const { selectionStart, selectionEnd, selectionDirection, scrollTop } = body;
    if (!keepCursor) body.focus();
    let inserted = false;
    if (document.activeElement === body) {
      body.setSelectionRange(at, at);
      // Deprecated, but the only way to insert text that Undo can take back. It fires "input" itself.
      inserted = document.execCommand('insertText', false, markdown);
    }
    if (!inserted) {
      body.setRangeText(markdown, at, at, 'end');
      body.dispatchEvent(new Event('input', { bubbles: true }));
    }
    if (keepCursor) {
      const moved = (position) => (position > at ? position + markdown.length : position);
      body.setSelectionRange(moved(selectionStart), moved(selectionEnd), selectionDirection);
      body.scrollTop = scrollTop;
    } else {
      const description = at + markdown.indexOf('![') + 2;
      body.setSelectionRange(description, description);
    }
  }

  function addImages(files) {
    if (uploads === 0) {
      imageError.hidden = true;
      imageError.textContent = '';
    }
    let previousId = null; // of the files added together
    for (const file of files) {
      uploads++;
      imageStatus.textContent = 'Adding image…';
      queue = queue.then(async () => {
        const editsBefore = edits;
        let done = '';
        try {
          const id = await upload(file);
          // The first image takes the cursor, unless the writer typed during the upload.
          insertImage(id, previousId, previousId !== null || edits !== editsBefore);
          previousId = id;
          done = 'Image added. Describe it between the square brackets.';
        } catch (error) {
          const line = document.createElement('span');
          line.textContent = `Not added: ${file.name}. ${error.message}`;
          imageError.append(line);
          imageError.hidden = false;
        }
        uploads--;
        if (uploads === 0) imageStatus.textContent = done;
      });
    }
  }

  document.getElementById('add-image').addEventListener('click', () => imageInput.click());

  imageInput.addEventListener('change', () => {
    addImages([...imageInput.files]);
    imageInput.value = ''; // so the same file can be chosen again
  });

  body.addEventListener('paste', (event) => {
    const files = [...event.clipboardData.files];
    // Text copied from a word processor often comes with a picture of itself.
    if (files.length === 0 || event.clipboardData.getData('text/plain')) return;
    event.preventDefault();
    addImages(files);
  });

  // Anywhere on the page: the browser would otherwise open the file in place of the editor.
  document.addEventListener('dragover', (event) => {
    if (event.dataTransfer.types.includes('Files')) event.preventDefault();
  });
  document.addEventListener('drop', (event) => {
    if (!event.dataTransfer.types.includes('Files')) return;
    event.preventDefault();
    addImages([...event.dataTransfer.files]);
  });

  window.addEventListener('beforeunload', (event) => {
    if (leaving || (edits <= savedEdits && uploads === 0)) return;
    event.preventDefault();
    event.returnValue = '';
  });
})();
