// CareJourney India — Searchable ISO Country Dropdown, Auto-Suggested Region,
// and Live Filtered Preferred Hospitals Checklist (max 3, 20-second refresh)
(function () {
  var searchInput = document.getElementById('q-country-search');
  var countrySelect = document.getElementById('q-country-code');
  var regionSelect = document.getElementById('q-region');
  var preferredCurrencyInput = document.getElementById('q-preferred-currency');
  var southAsiaNotice = document.getElementById('q-south-asia-notice');
  var box = document.getElementById('preferred-hospitals-box');

  function updateSouthAsiaNotice() {
    if (!southAsiaNotice || !regionSelect) return;
    southAsiaNotice.classList.toggle('d-none', regionSelect.value !== 'south_asia');
  }

  if (countrySelect) {
    // Preserve optgroup structure when filtering countries
    var groupedData = [];
    Array.prototype.slice.call(countrySelect.children).forEach(function (child) {
      if (child.tagName === 'OPTGROUP') {
        groupedData.push({
          isGroup: true,
          label: child.label,
          options: Array.prototype.slice.call(child.querySelectorAll('option')).map(function (opt) {
            return {
              value: opt.value,
              text: opt.text,
              region: opt.getAttribute('data-region') || '',
              currency: opt.getAttribute('data-currency') || ''
            };
          })
        });
      } else if (child.tagName === 'OPTION') {
        groupedData.push({
          isGroup: false,
          value: child.value,
          text: child.text,
          region: child.getAttribute('data-region') || '',
          currency: child.getAttribute('data-currency') || ''
        });
      }
    });

    if (searchInput) {
      searchInput.addEventListener('input', function () {
        var q = searchInput.value.trim().toLowerCase();
        var prevValue = countrySelect.value;
        countrySelect.innerHTML = '';

        groupedData.forEach(function (entry) {
          if (!entry.isGroup) {
            if (!entry.value || !q || entry.text.toLowerCase().indexOf(q) !== -1 || entry.value.toLowerCase() === q) {
              var opt = document.createElement('option');
              opt.value = entry.value;
              opt.text = entry.text;
              if (entry.region) opt.setAttribute('data-region', entry.region);
              if (entry.currency) opt.setAttribute('data-currency', entry.currency);
              if (entry.value === prevValue) opt.selected = true;
              countrySelect.appendChild(opt);
            }
          } else {
            var matching = entry.options.filter(function (item) {
              return !q || item.text.toLowerCase().indexOf(q) !== -1 || item.value.toLowerCase() === q;
            });
            if (matching.length) {
              var grp = document.createElement('optgroup');
              grp.label = entry.label;
              matching.forEach(function (item) {
                var o = document.createElement('option');
                o.value = item.value;
                o.text = item.text;
                if (item.region) o.setAttribute('data-region', item.region);
                if (item.currency) o.setAttribute('data-currency', item.currency);
                if (item.value === prevValue) o.selected = true;
                grp.appendChild(o);
              });
              countrySelect.appendChild(grp);
            }
          }
        });
      });

      searchInput.addEventListener('keydown', function (ev) {
        if (ev.key === 'ArrowDown') {
          ev.preventDefault();
          countrySelect.focus();
        }
      });
    }

    countrySelect.addEventListener('change', function () {
      var selectedOpt = countrySelect.options[countrySelect.selectedIndex];
      if (!selectedOpt) return;
      var suggested = selectedOpt.getAttribute('data-region');
      if (suggested && regionSelect) {
        regionSelect.value = suggested;
      }
      var suggestedCurrency = selectedOpt.getAttribute('data-currency');
      if (suggestedCurrency) {
        if (preferredCurrencyInput) preferredCurrencyInput.value = suggestedCurrency;
        if (box) box.dataset.currency = suggestedCurrency;
      }
      updateSouthAsiaNotice();
      if (typeof refreshHospitalOptions === 'function') refreshHospitalOptions();
      if (typeof refreshAddons === 'function') refreshAddons();
    });
  }

  if (regionSelect) {
    regionSelect.addEventListener('change', updateSouthAsiaNotice);
    updateSouthAsiaNotice();
  }

  // Preferred Hospitals Checklist (up to 3, live filtered + 20s polling)
  var cityFilter = document.getElementById('q-city-filter');
  var treatmentFilter = document.getElementById('q-treatment');
  var optionsContainer = document.getElementById('q-hospital-options');
  var countEl = document.getElementById('q-hospital-count');

  if (!box || !optionsContainer) return;

  var selectedOrder = [];
  var initialRaw = box.getAttribute('data-initial-selected') || '';
  if (initialRaw) {
    initialRaw.split(',').forEach(function (slug) {
      var trimmed = slug.trim();
      if (trimmed && selectedOrder.indexOf(trimmed) === -1 && selectedOrder.length < 3) {
        selectedOrder.push(trimmed);
      }
    });
  }

  function updateCheckboxLimits() {
    var boxes = optionsContainer.querySelectorAll('.cj-hosp-checkbox');
    if (countEl) {
      countEl.textContent = selectedOrder.length + ' / 3';
    }
    boxes.forEach(function (cb) {
      cb.disabled = !cb.checked && selectedOrder.length >= 3;
      var orderBadge = cb.parentElement ? cb.parentElement.querySelector('.cj-order-badge') : null;
      var idx = selectedOrder.indexOf(cb.value);
      if (orderBadge) {
        orderBadge.textContent = idx >= 0 ? '#' + (idx + 1) : '';
        orderBadge.classList.toggle('d-none', idx < 0);
      }
    });
  }

  function bindCheckboxes() {
    optionsContainer.querySelectorAll('.cj-hosp-checkbox').forEach(function (cb) {
      cb.addEventListener('change', function () {
        if (cb.checked) {
          if (selectedOrder.length >= 3) {
            cb.checked = false;
          } else if (selectedOrder.indexOf(cb.value) === -1) {
            selectedOrder.push(cb.value);
          }
        } else {
          selectedOrder = selectedOrder.filter(function (s) { return s !== cb.value; });
        }
        updateCheckboxLimits();
      });
    });
    updateCheckboxLimits();
  }

  function badgeClass(code) {
    if (code === 'PREMIUM') return 'badge rounded-pill badge-premium ms-1';
    if (code === 'STANDARD') return 'badge rounded-pill badge-standard ms-1';
    return 'badge rounded-pill badge-value ms-1';
  }

  function renderHospitalOptions(items) {
    optionsContainer.innerHTML = '';
    if (!items || !items.length) {
      var emptyDiv = document.createElement('div');
      emptyDiv.className = 'col-12';
      var emptyMsg = document.createElement('div');
      emptyMsg.className = 'p-3 rounded border bg-light small text-muted';
      emptyMsg.textContent = 'No published hospitals match this city and treatment.';
      emptyDiv.appendChild(emptyMsg);
      optionsContainer.appendChild(emptyDiv);
      updateCheckboxLimits();
      return;
    }

    items.forEach(function (h) {
      var col = document.createElement('div');
      col.className = 'col-12 col-md-6';

      var label = document.createElement('label');
      label.className = 'd-flex align-items-start gap-2 p-3 rounded border bg-light h-100';

      var input = document.createElement('input');
      input.type = 'checkbox';
      input.name = 'preferredHospitalSlugs';
      input.value = h.slug;
      input.className = 'form-check-input mt-1 cj-hosp-checkbox';
      input.checked = selectedOrder.indexOf(h.slug) !== -1;

      var body = document.createElement('span');
      body.className = 'flex-grow-1 small';

      var top = document.createElement('span');
      top.className = 'd-flex justify-content-between align-items-center gap-1';
      var nameSpan = document.createElement('span');
      nameSpan.className = 'fw-bold';
      nameSpan.textContent = h.name;
      var orderBadge = document.createElement('span');
      orderBadge.className = 'badge bg-primary cj-order-badge d-none';
      top.appendChild(nameSpan);
      top.appendChild(orderBadge);
      body.appendChild(top);

      var citySpan = document.createElement('span');
      citySpan.className = 'text-muted';
      citySpan.textContent = h.cityName + (h.accreditations && h.accreditations.length ? ' · ' + h.accreditations.join(', ') : '');
      body.appendChild(citySpan);

      var catBadge = document.createElement('span');
      catBadge.className = badgeClass(h.categoryCode);
      catBadge.textContent = h.category;
      body.appendChild(catBadge);

      var priceSpan = document.createElement('span');
      priceSpan.className = 'd-block mt-1 fw-semibold text-primary';
      priceSpan.textContent = h.formattedPrice + (h.formattedInr ? ' (' + h.formattedInr + ')' : '');
      body.appendChild(priceSpan);

      label.appendChild(input);
      label.appendChild(body);
      col.appendChild(label);
      optionsContainer.appendChild(col);
    });

    bindCheckboxes();
  }

  function refreshHospitalOptions() {
    var params = new URLSearchParams();
    if (cityFilter && cityFilter.value) params.set('city', cityFilter.value);
    if (treatmentFilter && treatmentFilter.value) params.set('treatment', treatmentFilter.value);
    if (box.dataset.currency) params.set('currency', box.dataset.currency);

    fetch('/api/hospitals/options?' + params.toString(), { headers: { Accept: 'application/json' } })
      .then(function (r) { return r.ok ? r.json() : null; })
      .then(function (items) {
        if (items) renderHospitalOptions(items);
      })
      .catch(function () {});
  }

  var addonsContainer = document.getElementById('q-addons-list');

  function renderAddons(items) {
    if (!addonsContainer || !items) return;
    var checked = [];
    addonsContainer.querySelectorAll('input[name="addons"]:checked').forEach(function (cb) {
      checked.push(cb.value);
    });
    addonsContainer.innerHTML = '';
    items.forEach(function (optText, idx) {
      var col = document.createElement('div');
      col.className = 'col-md-6';

      var wrap = document.createElement('div');
      wrap.className = 'form-check p-2 rounded border bg-light ps-5';

      var cb = document.createElement('input');
      cb.className = 'form-check-input';
      cb.type = 'checkbox';
      cb.name = 'addons';
      cb.id = 'addon-' + idx;
      cb.value = optText;
      cb.checked = checked.indexOf(optText) !== -1;

      var lbl = document.createElement('label');
      lbl.className = 'form-check-label small';
      lbl.setAttribute('for', cb.id);
      lbl.textContent = optText;

      wrap.appendChild(cb);
      wrap.appendChild(lbl);
      col.appendChild(wrap);
      addonsContainer.appendChild(col);
    });
  }

  function refreshAddons() {
    if (!addonsContainer) return;
    var params = new URLSearchParams();
    if (cityFilter && cityFilter.value) params.set('city', cityFilter.value);
    if (box.dataset.currency) params.set('currency', box.dataset.currency);

    fetch('/api/addons?' + params.toString(), { headers: { Accept: 'application/json' } })
      .then(function (r) { return r.ok ? r.json() : null; })
      .then(function (items) {
        if (items) renderAddons(items);
      })
      .catch(function () {});
  }

  if (cityFilter) {
    cityFilter.addEventListener('change', function () {
      refreshHospitalOptions();
      refreshAddons();
    });
  }
  if (treatmentFilter) treatmentFilter.addEventListener('change', refreshHospitalOptions);

  var transplantNotice = document.getElementById('q-transplant-notice');
  function updateTransplantNotice() {
    if (!treatmentFilter || !transplantNotice) return;
    var opt = treatmentFilter.options[treatmentFilter.selectedIndex];
    var isTransplant = opt && opt.getAttribute('data-transplant') === 'true';
    transplantNotice.classList.toggle('d-none', !isTransplant);
  }
  if (treatmentFilter) {
    treatmentFilter.addEventListener('change', updateTransplantNotice);
    updateTransplantNotice();
  }

  bindCheckboxes();
  refreshHospitalOptions();
  refreshAddons();
  setInterval(function () {
    refreshHospitalOptions();
    refreshAddons();
  }, 20000);

  // 3-Step Progressive Quote Form Navigation, Validation & Final Review Summary
  var quoteForm = document.getElementById('cj-quote-form');
  var stepContainers = Array.prototype.slice.call(document.querySelectorAll('.cj-quote-step'));
  var stepButtons = Array.prototype.slice.call(document.querySelectorAll('[data-step-btn]'));
  var progressBar = document.getElementById('q-step-progress');
  var stepAlert = document.getElementById('q-step-alert');
  var reviewDl = document.getElementById('q-review-summary');

  if (quoteForm && stepContainers.length === 3) {
    var currentStep = parseInt(quoteForm.getAttribute('data-initial-step') || '1', 10) || 1;

    function hideStepError() {
      if (stepAlert) {
        stepAlert.classList.add('d-none');
        stepAlert.textContent = '';
      }
    }

    function showStepError(msg) {
      if (!stepAlert) return;
      stepAlert.textContent = msg;
      stepAlert.classList.remove('d-none');
      stepAlert.scrollIntoView({ behavior: 'smooth', block: 'nearest' });
    }

    function validateStep(stepNum) {
      hideStepError();
      if (stepNum === 1) {
        var nameVal = (document.getElementById('q-name') || {}).value || '';
        var contactVal = (document.getElementById('q-contact') || {}).value || '';
        var countryVal = (countrySelect || {}).value || '';
        var daysVal = parseInt(((document.getElementById('q-days') || {}).value || '0'), 10);
        if (!nameVal.trim() || !contactVal.trim() || !countryVal.trim() || isNaN(daysVal) || daysVal < 1 || daysVal > 365) {
          showStepError(quoteForm.getAttribute('data-msg-step1-err') || 'Please complete your full name, contact details, country, and planned days (1–365).');
          return false;
        }
      }
      return true;
    }

    function populateReviewSummary() {
      if (!reviewDl) return;
      reviewDl.innerHTML = '';

      var nameEl = document.getElementById('q-name');
      var contactEl = document.getElementById('q-contact');
      var daysEl = document.getElementById('q-days');
      var reportEl = document.getElementById('q-report');

      var countryText = (countrySelect && countrySelect.selectedIndex >= 0)
        ? countrySelect.options[countrySelect.selectedIndex].text
        : '—';
      var treatmentText = (treatmentFilter && treatmentFilter.selectedIndex > 0)
        ? treatmentFilter.options[treatmentFilter.selectedIndex].text
        : 'To be recommended';

      var selectedHospitalNames = [];
      optionsContainer.querySelectorAll('.cj-hosp-checkbox:checked').forEach(function (cb) {
        var cardText = cb.parentElement ? cb.parentElement.querySelector('.fw-bold') : null;
        selectedHospitalNames.push(cardText ? cardText.textContent.trim() : cb.value);
      });

      var selectedAddons = [];
      if (addonsContainer) {
        addonsContainer.querySelectorAll('input[name="addons"]:checked').forEach(function (cb) {
          selectedAddons.push(cb.value);
        });
      }

      var fileLabel = (reportEl && reportEl.files && reportEl.files.length)
        ? reportEl.files[0].name
        : 'None attached';

      var exploreToggleEl = document.getElementById('q-explore-toggle');
      var selectedExploreDests = [];
      document.querySelectorAll('.q-explore-dest-cb:checked').forEach(function (cb) {
        selectedExploreDests.push(cb.value);
      });
      var travelBudgetPreviewEl = document.getElementById('q-travel-budget-preview');
      var exploreSummary = (exploreToggleEl && exploreToggleEl.checked)
        ? ((selectedExploreDests.length ? selectedExploreDests.length + ' destination(s)' : 'Travel budget active')
            + (travelBudgetPreviewEl && travelBudgetPreviewEl.textContent !== '—' ? ' · ' + travelBudgetPreviewEl.textContent : ''))
        : 'Skipped (medical enquiry only)';

      var extHospEl = document.getElementById('q-external-hospital');
      var extHospVal = (extHospEl && extHospEl.value.trim()) ? extHospEl.value.trim() : '';

      var pairs = [
        ['Patient', (nameEl && nameEl.value.trim()) ? nameEl.value.trim() : '—'],
        ['Contact', (contactEl && contactEl.value.trim()) ? contactEl.value.trim() : '—'],
        ['Country', countryText],
        ['Planned Stay', (daysEl && daysEl.value) ? (daysEl.value + ' days') : '—'],
        ['Treatment', treatmentText],
        ['Preferred Hospitals', selectedHospitalNames.length ? selectedHospitalNames.join(' · ') : (extHospVal ? extHospVal + ' (External Place Preference)' : 'Open / Recommend best match')],
        ['Explore India Plan', exploreSummary],
        ['Add-ons', selectedAddons.length ? selectedAddons.join(', ') : 'None'],
        ['Medical Report', fileLabel]
      ];
      if (extHospVal && selectedHospitalNames.length) {
        pairs.splice(6, 0, ['External Hospital Preference', extHospVal]);
      }

      pairs.forEach(function (pair) {
        var dt = document.createElement('dt');
        dt.className = 'col-sm-4 text-muted fw-semibold';
        dt.textContent = pair[0];
        var dd = document.createElement('dd');
        dd.className = 'col-sm-8 mb-1';
        dd.textContent = pair[1];
        reviewDl.appendChild(dt);
        reviewDl.appendChild(dd);
      });
    }

    function showStep(targetStep) {
      currentStep = Math.max(1, Math.min(3, targetStep));
      hideStepError();

      stepContainers.forEach(function (panel) {
        var s = parseInt(panel.getAttribute('data-quote-step'), 10);
        panel.classList.toggle('d-none', s !== currentStep);
      });

      stepButtons.forEach(function (btn) {
        var s = parseInt(btn.getAttribute('data-step-btn'), 10);
        btn.classList.toggle('is-active', s === currentStep);
        btn.classList.toggle('is-complete', s < currentStep);
        btn.setAttribute('aria-current', s === currentStep ? 'step' : 'false');
        var badge = btn.querySelector('.badge');
        if (badge) {
          badge.className = 'badge rounded-pill ' + (s < currentStep ? 'bg-success' : (s === currentStep ? 'bg-primary' : 'bg-secondary'));
        }
      });

      if (progressBar) {
        var pct = currentStep === 1 ? 33 : (currentStep === 2 ? 67 : 100);
        progressBar.style.width = pct + '%';
        progressBar.setAttribute('aria-valuenow', String(pct));
      }

      if (currentStep === 3) {
        populateReviewSummary();
      }
    }

    document.querySelectorAll('.cj-next-btn').forEach(function (btn) {
      btn.addEventListener('click', function () {
        var next = parseInt(btn.getAttribute('data-next-step'), 10);
        if (validateStep(currentStep)) {
          showStep(next);
        }
      });
    });

    document.querySelectorAll('.cj-prev-btn').forEach(function (btn) {
      btn.addEventListener('click', function () {
        var prev = parseInt(btn.getAttribute('data-prev-step'), 10);
        showStep(prev);
      });
    });

    stepButtons.forEach(function (btn) {
      btn.addEventListener('click', function () {
        var target = parseInt(btn.getAttribute('data-step-btn'), 10);
        if (target <= currentStep || validateStep(currentStep)) {
          showStep(target);
        }
      });
    });

    var reportInput = document.getElementById('q-report');
    if (reportInput) {
      reportInput.addEventListener('change', function () {
        if (currentStep === 3) populateReviewSummary();
      });
    }

    quoteForm.addEventListener('submit', function (ev) {
      var consentBox = document.getElementById('q-privacy-consent');
      if (!validateStep(1)) {
        ev.preventDefault();
        showStep(1);
        return;
      }
      if (consentBox && !consentBox.checked) {
        ev.preventDefault();
        showStep(3);
        showStepError(quoteForm.getAttribute('data-msg-consent-err') || 'Please confirm the privacy acknowledgement before submitting your request.');
        consentBox.focus();
      }
    });

    showStep(currentStep);
  }

  // Optional Explore India Panel + SessionStorage Hydration from /explore-india
  var exploreToggle = document.getElementById('q-explore-toggle');
  var exploreFields = document.getElementById('q-explore-fields');
  var exploreBox = document.getElementById('q-explore-box');
  var budgetPreview = document.getElementById('q-travel-budget-preview');

  function updateExploreVisibility() {
    if (exploreToggle && exploreFields) {
      exploreFields.classList.toggle('d-none', !exploreToggle.checked);
    }
  }

  function recalcInlineTravelBudget() {
    if (!exploreToggle || !exploreToggle.checked || !exploreBox) return;
    var dests = [];
    document.querySelectorAll('.q-explore-dest-cb:checked').forEach(function (cb) { dests.push(cb.value); });
    var daysVal = parseInt(((document.getElementById('q-days') || {}).value || '7'), 10) || 7;
    var trEl = document.getElementById('q-travellers');
    var cpEl = document.getElementById('q-companions');
    var btEl = document.getElementById('q-budget-tier');
    var atEl = document.getElementById('q-accom-tier');
    var curInput = document.getElementById('q-travel-currency');
    var curr = (curInput && curInput.value) ? curInput.value : (box ? box.dataset.currency : 'USD');

    var csrfToken = exploreBox.getAttribute('data-csrf-token') || '';
    var csrfHeader = exploreBox.getAttribute('data-csrf-header') || 'X-CSRF-TOKEN';
    var headers = { 'Content-Type': 'application/json', Accept: 'application/json' };
    if (csrfToken) headers[csrfHeader] = csrfToken;

    fetch('/api/explore/budget', {
      method: 'POST',
      credentials: 'same-origin',
      headers: headers,
      body: JSON.stringify({
        citySlug: cityFilter ? cityFilter.value : 'delhi',
        currency: curr,
        budgetTier: btEl ? btEl.value : 'STANDARD',
        accommodationTier: atEl ? atEl.value : 'STANDARD',
        travellers: trEl ? (parseInt(trEl.value, 10) || 1) : 1,
        companions: cpEl ? (parseInt(cpEl.value, 10) || 0) : 0,
        travelDays: daysVal,
        destinationSlugs: dests,
        overrides: null
      })
    })
      .then(function (r) { return r.ok ? r.json() : null; })
      .then(function (res) {
        if (!res) return;
        if (budgetPreview) budgetPreview.textContent = res.totalRangeConverted + ' (' + res.totalRangeInr + ')';
        var minEl = document.getElementById('q-tourism-min-inr');
        var maxEl = document.getElementById('q-tourism-max-inr');
        var bdEl = document.getElementById('q-budget-json');
        if (minEl) minEl.value = String(res.totalMinInr);
        if (maxEl) maxEl.value = String(res.totalMaxInr);
        if (bdEl && (!bdEl.value || !bdEl.getAttribute('data-imported'))) {
          bdEl.value = JSON.stringify(res.breakdown || []);
        }
      })
      .catch(function () {});
  }

  if (exploreToggle) {
    exploreToggle.addEventListener('change', function () {
      updateExploreVisibility();
      recalcInlineTravelBudget();
    });
    updateExploreVisibility();
  }

  document.querySelectorAll('.q-explore-dest-cb, #q-budget-tier, #q-accom-tier, #q-travellers, #q-companions')
    .forEach(function (el) {
      el.addEventListener('change', recalcInlineTravelBudget);
    });

  // Hydrate saved plan from /explore-india if user clicked "Apply Plan to Quote Form"
  try {
    var rawPlan = window.sessionStorage.getItem('cj_explore_plan');
    if (rawPlan) {
      var plan = JSON.parse(rawPlan);
      window.sessionStorage.removeItem('cj_explore_plan');
      if (exploreToggle && plan.exploreEnabled) {
        exploreToggle.checked = true;
        updateExploreVisibility();
        if (plan.treatmentStartDate) (document.getElementById('q-treat-start') || {}).value = plan.treatmentStartDate;
        if (plan.treatmentEndDate) (document.getElementById('q-treat-end') || {}).value = plan.treatmentEndDate;
        if (plan.sightseeingStartDate) (document.getElementById('q-sight-start') || {}).value = plan.sightseeingStartDate;
        if (plan.travellerCount) (document.getElementById('q-travellers') || {}).value = plan.travellerCount;
        if (plan.companionCount !== undefined) (document.getElementById('q-companions') || {}).value = plan.companionCount;
        if (plan.budgetTier) (document.getElementById('q-budget-tier') || {}).value = plan.budgetTier;
        if (plan.accommodationTier) (document.getElementById('q-accom-tier') || {}).value = plan.accommodationTier;
        if (plan.selectedCurrency) (document.getElementById('q-travel-currency') || {}).value = plan.selectedCurrency;
        if (plan.travelPreferences) (document.getElementById('q-travel-prefs') || {}).value = plan.travelPreferences;
        if (plan.travelDays) (document.getElementById('q-days') || {}).value = plan.travelDays;
        if (Array.isArray(plan.selectedDestinations)) {
          document.querySelectorAll('.q-explore-dest-cb').forEach(function (cb) {
            cb.checked = plan.selectedDestinations.indexOf(cb.value) !== -1;
          });
        }
        var bdEl = document.getElementById('q-budget-json');
        if (bdEl && plan.breakdown) {
          bdEl.value = JSON.stringify(plan.breakdown);
          bdEl.setAttribute('data-imported', '1');
        }
        var itEl = document.getElementById('q-itinerary-json');
        if (itEl && plan.itinerary) itEl.value = JSON.stringify(plan.itinerary);
        recalcInlineTravelBudget();
      }
    }
  } catch (e) {}
})();
