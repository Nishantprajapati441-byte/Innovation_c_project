// CareJourney India — Admin Patients delete confirmation, bulk actions, and edit helpers
(function () {
  // Single delete confirmation modal
  var singleModalEl = document.getElementById('delete-patient-modal');
  var singleConfirmBtn = document.getElementById('confirm-delete-patient-btn');
  var singleTargetEl = document.getElementById('delete-patient-modal-target');
  var activeDeleteForm = null;

  document.querySelectorAll('.cj-delete-patient-trigger').forEach(function (btn) {
    btn.addEventListener('click', function () {
      activeDeleteForm = btn.closest('form');
      var pid = btn.getAttribute('data-patient-id') || '';
      if (singleTargetEl) {
        singleTargetEl.textContent = pid ? 'Request #' + pid : '';
      }
      if (singleModalEl && window.bootstrap && window.bootstrap.Modal) {
        window.bootstrap.Modal.getOrCreateInstance(singleModalEl).show();
      } else if (activeDeleteForm && window.confirm('Permanently delete this patient request and uploaded report file?')) {
        activeDeleteForm.submit();
      }
    });
  });

  if (singleConfirmBtn) {
    singleConfirmBtn.addEventListener('click', function () {
      if (activeDeleteForm) {
        activeDeleteForm.submit();
      }
    });
  }

  // Bulk select & bulk delete confirmation modal
  var selectAll = document.getElementById('select-all-patients');
  var bulkBtn = document.getElementById('bulk-delete-btn');
  var selectedCountEl = document.getElementById('selected-count');
  var bulkModalEl = document.getElementById('bulk-delete-modal');
  var bulkSummaryEl = document.getElementById('bulk-delete-modal-summary');
  var bulkHiddenContainer = document.getElementById('bulk-delete-hidden-ids');
  var rowBoxes = Array.prototype.slice.call(document.querySelectorAll('.cj-patient-checkbox'));

  function getSelectedIds() {
    return rowBoxes.filter(function (cb) { return cb.checked; }).map(function (cb) { return cb.value; });
  }

  function updateBulkState() {
    var ids = getSelectedIds();
    if (selectedCountEl) selectedCountEl.textContent = String(ids.length);
    if (bulkBtn) bulkBtn.disabled = ids.length === 0;
    if (selectAll && rowBoxes.length > 0) {
      selectAll.checked = ids.length === rowBoxes.length;
    }
  }

  if (selectAll) {
    selectAll.addEventListener('change', function () {
      rowBoxes.forEach(function (cb) { cb.checked = selectAll.checked; });
      updateBulkState();
    });
  }

  rowBoxes.forEach(function (cb) {
    cb.addEventListener('change', updateBulkState);
  });

  if (bulkBtn) {
    bulkBtn.addEventListener('click', function () {
      var ids = getSelectedIds();
      if (!ids.length) return;
      if (bulkSummaryEl) {
        bulkSummaryEl.textContent = 'Delete ' + ids.length + ' selected patient request(s)? This permanently removes their data and uploaded report files.';
      }
      if (bulkHiddenContainer) {
        bulkHiddenContainer.innerHTML = '';
        ids.forEach(function (idVal) {
          var input = document.createElement('input');
          input.type = 'hidden';
          input.name = 'selectedIds';
          input.value = idVal;
          bulkHiddenContainer.appendChild(input);
        });
      }
      if (bulkModalEl && window.bootstrap && window.bootstrap.Modal) {
        window.bootstrap.Modal.getOrCreateInstance(bulkModalEl).show();
      } else if (window.confirm('Delete ' + ids.length + ' selected patient request(s)?')) {
        var form = document.getElementById('bulk-delete-form');
        if (form) form.submit();
      }
    });
  }

  // Edit page: searchable country dropdown + region suggestion
  var countrySearch = document.getElementById('e-country-search');
  var countrySelect = document.getElementById('e-country-code');
  var regionSelect = document.getElementById('e-region');

  if (countrySelect) {
    var allCountries = Array.prototype.slice.call(countrySelect.options).map(function (opt) {
      return { value: opt.value, text: opt.text, region: opt.getAttribute('data-region') || '' };
    });
    if (countrySearch) {
      countrySearch.addEventListener('input', function () {
        var q = countrySearch.value.trim().toLowerCase();
        var prev = countrySelect.value;
        countrySelect.innerHTML = '';
        allCountries.forEach(function (item) {
          if (!item.value || !q || item.text.toLowerCase().indexOf(q) !== -1 || item.value.toLowerCase() === q) {
            var opt = document.createElement('option');
            opt.value = item.value;
            opt.text = item.text;
            if (item.region) opt.setAttribute('data-region', item.region);
            if (item.value === prev) opt.selected = true;
            countrySelect.appendChild(opt);
          }
        });
      });
    }
    countrySelect.addEventListener('change', function () {
      var sel = countrySelect.options[countrySelect.selectedIndex];
      if (!sel || !regionSelect) return;
      var suggested = sel.getAttribute('data-region');
      if (suggested) regionSelect.value = suggested;
    });
  }

  // Edit page: preferred hospitals max-3 order tracking
  var editHospBox = document.getElementById('admin-edit-hospitals-box');
  if (editHospBox) {
    var countEl = document.getElementById('e-hospital-count');
    var hospBoxes = Array.prototype.slice.call(editHospBox.querySelectorAll('.cj-edit-hosp-checkbox'));
    var selectedOrder = [];
    var raw = editHospBox.getAttribute('data-initial-selected') || '';
    raw.split(',').forEach(function (s) {
      var t = s.trim();
      if (t && selectedOrder.indexOf(t) === -1 && selectedOrder.length < 3) selectedOrder.push(t);
    });

    function refreshOrderUi() {
      if (countEl) countEl.textContent = selectedOrder.length + ' / 3';
      hospBoxes.forEach(function (cb) {
        cb.disabled = !cb.checked && selectedOrder.length >= 3;
        var badge = cb.parentElement ? cb.parentElement.querySelector('.cj-edit-order-badge') : null;
        var idx = selectedOrder.indexOf(cb.value);
        if (badge) {
          badge.textContent = idx >= 0 ? '#' + (idx + 1) : '';
          badge.classList.toggle('d-none', idx < 0);
        }
      });
    }

    hospBoxes.forEach(function (cb) {
      cb.addEventListener('change', function () {
        if (cb.checked) {
          if (selectedOrder.length >= 3) cb.checked = false;
          else if (selectedOrder.indexOf(cb.value) === -1) selectedOrder.push(cb.value);
        } else {
          selectedOrder = selectedOrder.filter(function (s) { return s !== cb.value; });
        }
        refreshOrderUi();
      });
    });
    refreshOrderUi();
  }
})();
