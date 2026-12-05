// CareJourney India — Confirmation Modal wiring for Admin City Tours deletions
(function () {
  var modalEl = document.getElementById('delete-tour-modal');
  if (!modalEl) return;

  var confirmBtn = document.getElementById('confirm-delete-tour-btn');
  var nameEl = document.getElementById('delete-tour-modal-name');
  var activeForm = null;

  document.querySelectorAll('.cj-delete-tour-trigger').forEach(function (btn) {
    btn.addEventListener('click', function () {
      activeForm = btn.closest('form');
      if (nameEl) {
        nameEl.textContent = btn.getAttribute('data-tour-name') || '';
      }
      if (window.bootstrap && window.bootstrap.Modal) {
        window.bootstrap.Modal.getOrCreateInstance(modalEl).show();
      } else if (activeForm && window.confirm('Delete this tour? This cannot be undone.')) {
        activeForm.submit();
      }
    });
  });

  if (confirmBtn) {
    confirmBtn.addEventListener('click', function () {
      if (activeForm) {
        activeForm.submit();
      }
    });
  }
})();
