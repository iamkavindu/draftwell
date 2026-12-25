// Shows <time datetime="..."> elements in the reader's own time zone.
(() => {
  function localise(root) {
    root.querySelectorAll('time[datetime]').forEach((el) => {
      const date = new Date(el.getAttribute('datetime'));
      if (Number.isNaN(date.getTime())) return;
      el.textContent =
        el.dataset.format === 'time'
          ? date.toLocaleTimeString([], { timeStyle: 'medium' })
          : date.toLocaleString([], { dateStyle: 'medium', timeStyle: 'short' });
    });
  }
  document.addEventListener('DOMContentLoaded', () => localise(document));
  document.addEventListener('htmx:after:swap', () => localise(document));
})();
