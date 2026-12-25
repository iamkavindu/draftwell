// A second click on Publish would send the form again, and its answer would replace the first one.
(() => {
  const form = document.getElementById('publish-form');
  if (!form) return;
  const button = form.querySelector('button[type="submit"]');

  form.addEventListener('submit', () => {
    button.disabled = true;
  });

  // The browser's Back button can bring this page back as it was left.
  window.addEventListener('pageshow', () => {
    button.disabled = false;
  });
})();
