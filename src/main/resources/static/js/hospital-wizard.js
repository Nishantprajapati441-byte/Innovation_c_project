// CareJourney India — 9-Step Admin Hospital Setup Wizard
(function () {
  var form = document.getElementById('hospital-wizard-form');
  if (!form) return;

  var steps = Array.prototype.slice.call(document.querySelectorAll('.wiz-step'));
  var stepNumEl = document.getElementById('wiz-step-num');
  var progressEl = document.getElementById('wiz-progress');
  var errorEl = document.getElementById('wiz-step-error');
  var prevBtn = document.getElementById('wiz-prev');
  var nextBtn = document.getElementById('wiz-next');
  var submitBtn = document.getElementById('wiz-submit');

  var currentStep = 1;
  var totalSteps = steps.length;

  function updateCategoryPreview() {
    var jci = document.getElementById('w-jci').checked;
    var nabh = document.getElementById('w-nabh').checked;
    var rating = parseFloat(document.getElementById('w-rating').value || '0');
    var badge = document.getElementById('w-category-preview');
    if (!badge) return;

    if (jci) {
      badge.textContent = 'Premium';
      badge.className = 'badge rounded-pill badge-premium px-3 py-2 fs-6';
    } else if (nabh && rating >= 4.5) {
      badge.textContent = 'Standard';
      badge.className = 'badge rounded-pill badge-standard px-3 py-2 fs-6';
    } else {
      badge.textContent = 'Value';
      badge.className = 'badge rounded-pill badge-value px-3 py-2 fs-6';
    }
  }

  function buildReview() {
    var box = document.getElementById('w-review-box');
    if (!box) return;
    box.innerHTML = '';
    var citySelect = document.getElementById('w-city');
    var newCity = document.getElementById('w-new-city').value.trim();
    var cityLabel = newCity || (citySelect.options[citySelect.selectedIndex] ? citySelect.options[citySelect.selectedIndex].text : '—');
    var catLabel = document.getElementById('w-category-preview').textContent;

    var formattedEl = document.getElementById('w-formatted-address');
    var latEl = document.getElementById('w-latitude');
    var lonEl = document.getElementById('w-longitude');
    var locationSummary = (latEl && lonEl && latEl.value.trim() && lonEl.value.trim())
      ? ((formattedEl && formattedEl.value.trim() ? formattedEl.value.trim() + ' — ' : '') + latEl.value.trim() + ', ' + lonEl.value.trim())
      : 'No coordinates set';

    var lines = [
      ['Hospital Name', document.getElementById('w-name').value],
      ['City', cityLabel],
      ['Status', document.getElementById('w-status').value],
      ['Address', document.getElementById('w-address').value],
      ['Location Coordinates', locationSummary],
      ['Auto-Computed Category', catLabel],
      ['Rating / Beds', document.getElementById('w-rating').value + ' ★ / ' + document.getElementById('w-beds').value + ' beds'],
      ['Desk Contact', document.getElementById('w-desk-name').value || '—']
    ];
    lines.forEach(function (pair) {
      var row = document.createElement('div');
      var b = document.createElement('strong');
      b.textContent = pair[0] + ': ';
      row.appendChild(b);
      row.appendChild(document.createTextNode(pair[1] || '—'));
      box.appendChild(row);
    });
  }

  function validateStep(step) {
    errorEl.classList.add('d-none');
    if (step === 1) {
      var name = document.getElementById('w-name').value.trim();
      var addr = document.getElementById('w-address').value.trim();
      var cityId = document.getElementById('w-city').value;
      var newCity = document.getElementById('w-new-city').value.trim();
      if (!name || !addr || (!cityId && !newCity)) {
        errorEl.textContent = 'Step 1 requires Hospital Name, City (existing or new), and Full Address.';
        errorEl.classList.remove('d-none');
        return false;
      }
      var latInput = document.getElementById('w-latitude');
      var lonInput = document.getElementById('w-longitude');
      var latRaw = latInput ? latInput.value.trim() : '';
      var lonRaw = lonInput ? lonInput.value.trim() : '';
      if ((latRaw === '') !== (lonRaw === '')) {
        errorEl.textContent = 'Please provide both Latitude and Longitude, or clear both to save without coordinates.';
        errorEl.classList.remove('d-none');
        return false;
      }
      if (latRaw !== '' && lonRaw !== '') {
        var latVal = parseFloat(latRaw);
        var lonVal = parseFloat(lonRaw);
        if (isNaN(latVal) || latVal < -90 || latVal > 90 || isNaN(lonVal) || lonVal < -180 || lonVal > 180) {
          errorEl.textContent = 'Latitude must be between -90 and 90, and Longitude must be between -180 and 180.';
          errorEl.classList.remove('d-none');
          return false;
        }
      }
    }
    if (step === 2) {
      var rating = parseFloat(document.getElementById('w-rating').value);
      var beds = parseInt(document.getElementById('w-beds').value, 10);
      if (isNaN(rating) || rating < 0 || rating > 5 || isNaN(beds) || beds < 1) {
        errorEl.textContent = 'Step 2 requires Rating between 0.0 and 5.0 and Beds >= 1.';
        errorEl.classList.remove('d-none');
        return false;
      }
    }
    return true;
  }

  function showStep(step) {
    currentStep = step;
    steps.forEach(function (el) {
      var s = parseInt(el.getAttribute('data-step'), 10);
      el.classList.toggle('d-none', s !== currentStep);
    });
    stepNumEl.textContent = String(currentStep);
    progressEl.style.width = Math.round((currentStep / totalSteps) * 100) + '%';
    prevBtn.disabled = currentStep === 1;
    nextBtn.classList.toggle('d-none', currentStep === totalSteps);
    submitBtn.classList.toggle('d-none', currentStep !== totalSteps);
    if (currentStep === totalSteps) {
      buildReview();
    }
    if (currentStep === 1) {
      var pickerEl = document.getElementById('admin-location-picker');
      if (pickerEl) pickerEl.dispatchEvent(new CustomEvent('carejourney:stepShown'));
    }
  }

  function addRepeatableRow(containerId, rowClass) {
    var container = document.getElementById(containerId);
    if (!container) return;
    var rows = container.querySelectorAll('.' + rowClass);
    var nextIndex = rows.length;
    var clone = rows[0].cloneNode(true);
    clone.querySelectorAll('input, select').forEach(function (input) {
      if (input.name) {
        input.name = input.name.replace(/\[\d+\]/, '[' + nextIndex + ']');
      }
      if (input.id) {
        input.id = input.id.replace(/\d+/, String(nextIndex));
      }
      if (input.type === 'checkbox') {
        input.checked = false;
      } else if (input.type !== 'file' && input.type !== 'hidden') {
        input.value = '';
      }
    });
    container.appendChild(clone);
  }

  prevBtn.addEventListener('click', function () {
    if (currentStep > 1) showStep(currentStep - 1);
  });

  nextBtn.addEventListener('click', function () {
    if (validateStep(currentStep) && currentStep < totalSteps) {
      showStep(currentStep + 1);
    }
  });

  document.getElementById('w-jci').addEventListener('change', updateCategoryPreview);
  document.getElementById('w-nabh').addEventListener('change', updateCategoryPreview);
  document.getElementById('w-rating').addEventListener('input', updateCategoryPreview);

  document.getElementById('add-treatment-row').addEventListener('click', function () {
    addRepeatableRow('treatment-rows', 'treatment-row');
  });
  document.getElementById('add-doctor-row').addEventListener('click', function () {
    addRepeatableRow('doctor-rows', 'doctor-row');
  });
  document.getElementById('add-stay-row').addEventListener('click', function () {
    addRepeatableRow('stay-rows', 'stay-row');
  });

  updateCategoryPreview();
  showStep(1);
})();
