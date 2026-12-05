// CareJourney India — Phase 13 Explore India interactive map, destination selector,
// multi-currency 8-category budget calculator, Chart.js chart, and medical-aware itinerary builder.
(function () {
  var root = document.getElementById('explore-root');
  if (!root) return;

  var csrfToken = root.dataset.csrfToken || '';
  var csrfHeader = root.dataset.csrfHeader || 'X-CSRF-TOKEN';

  var hospitalSelect = document.getElementById('ex-hospital-select');
  var citySelect = document.getElementById('ex-city-select');
  var categoryFilter = document.getElementById('ex-category-filter');
  var currencySelect = document.getElementById('ex-currency-select');
  var accomTierSelect = document.getElementById('ex-accom-tier');

  var treatStartInput = document.getElementById('ex-treat-start');
  var treatEndInput = document.getElementById('ex-treat-end');
  var sightStartInput = document.getElementById('ex-sight-start');
  var travellersInput = document.getElementById('ex-travellers');
  var companionsInput = document.getElementById('ex-companions');
  var travelDaysInput = document.getElementById('ex-travel-days');

  var scheduleBadge = document.getElementById('ex-schedule-badge');
  var scheduleWarning = document.getElementById('ex-schedule-warning');
  var destGrid = document.getElementById('ex-destinations-grid');
  var selectedCountEl = document.getElementById('ex-selected-count');
  var routeBox = document.getElementById('ex-route-box');
  var breakdownBody = document.getElementById('ex-breakdown-body');
  var itineraryListEl = document.getElementById('ex-itinerary-list');
  var loadStaysBtn = document.getElementById('ex-load-stays-btn');

  var state = {
    hospitalSlug: root.dataset.hospitalSlug || '',
    citySlug: root.dataset.citySlug || 'delhi',
    hospitalLat: parseFloat(root.dataset.hospitalLat || '28.6139'),
    hospitalLon: parseFloat(root.dataset.hospitalLon || '77.2090'),
    budgetTier: 'STANDARD',
    selectedDestinations: [],
    overrides: {},
    itinerary: [],
    latestBudget: null
  };

  var map = null;
  var markersLayer = null;
  var staysLayer = null;
  var routeLayer = null;
  var chart = null;

  function fetchJson(url, opts) {
    var headers = Object.assign({ Accept: 'application/json' }, (opts && opts.headers) || {});
    if (opts && opts.method && opts.method.toUpperCase() === 'POST' && csrfToken) {
      headers[csrfHeader] = csrfToken;
    }
    return fetch(url, Object.assign({ credentials: 'same-origin' }, opts || {}, { headers: headers }))
      .then(function (r) { return r.ok ? r.json() : null; });
  }

  function initMap() {
    var mapEl = document.getElementById('explore-map');
    if (!mapEl || typeof window.L === 'undefined' || map) return;
    map = window.L.map(mapEl).setView([state.hospitalLat, state.hospitalLon], 11);
    window.L.tileLayer('https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png', {
      maxZoom: 19,
      attribution: '&copy; OpenStreetMap contributors'
    }).addTo(map);
    markersLayer = window.L.layerGroup().addTo(map);
    staysLayer = window.L.layerGroup().addTo(map);
    routeLayer = window.L.layerGroup().addTo(map);
    renderMapMarkers();
  }

  function renderMapMarkers() {
    if (!map || !markersLayer) return;
    markersLayer.clearLayers();
    var bounds = [];

    var hMarker = window.L.circleMarker([state.hospitalLat, state.hospitalLon], {
      radius: 10, color: '#172554', fillColor: '#C5A46D', fillOpacity: 1, weight: 3
    }).bindPopup('<strong>Selected Hospital / Hub</strong>');
    hMarker.addTo(markersLayer);
    bounds.push([state.hospitalLat, state.hospitalLon]);

    document.querySelectorAll('.ex-dest-card').forEach(function (card) {
      var slug = card.getAttribute('data-slug');
      var lat = parseFloat(card.getAttribute('data-lat'));
      var lon = parseFloat(card.getAttribute('data-lon'));
      var name = card.getAttribute('data-name');
      if (isNaN(lat) || isNaN(lon)) return;
      var isSelected = state.selectedDestinations.indexOf(slug) !== -1;
      var m = window.L.circleMarker([lat, lon], {
        radius: isSelected ? 9 : 6,
        color: isSelected ? '#16A34A' : '#2563EB',
        fillColor: isSelected ? '#16A34A' : '#E0F2FE',
        fillOpacity: 0.9,
        weight: 2
      }).bindPopup('<strong>' + name + '</strong>');
      m.addTo(markersLayer);
      if (isSelected) bounds.push([lat, lon]);
    });

    if (bounds.length > 1) {
      map.fitBounds(bounds, { padding: [32, 32], maxZoom: 13 });
    } else {
      map.setView([state.hospitalLat, state.hospitalLon], 11);
    }
  }

  function refreshDestinationGrid() {
    var params = new URLSearchParams();
    if (state.hospitalSlug) params.set('hospital', state.hospitalSlug);
    if (state.citySlug) params.set('city', state.citySlug);
    if (categoryFilter && categoryFilter.value) params.set('category', categoryFilter.value);

    fetchJson('/api/explore/destinations?' + params.toString())
      .then(function (data) {
        if (!data) return;
        if (data.context) {
          state.citySlug = data.context.citySlug;
          state.hospitalLat = Number(data.context.latitude);
          state.hospitalLon = Number(data.context.longitude);
        }
        renderDestinations(data.destinations || []);
        renderMapMarkers();
        recalculateBudget();
      });
  }

  function renderDestinations(items) {
    if (!destGrid) return;
    destGrid.innerHTML = '';
    items.forEach(function (d) {
      var isSelected = state.selectedDestinations.indexOf(d.slug) !== -1;
      var col = document.createElement('div');
      col.className = 'col-md-6';

      var card = document.createElement('div');
      card.className = 'cj-card cj-card-hover h-100 overflow-hidden d-flex flex-column ex-dest-card';
      card.setAttribute('data-slug', d.slug);
      card.setAttribute('data-lat', d.latitude);
      card.setAttribute('data-lon', d.longitude);
      card.setAttribute('data-name', d.name);
      card.setAttribute('data-nearby', String(d.nearbyExcursion));

      var img = document.createElement('img');
      img.src = d.imagePath;
      img.alt = d.name;
      img.className = 'w-100';
      img.style.height = '120px';
      img.style.objectFit = 'cover';
      card.appendChild(img);

      var body = document.createElement('div');
      body.className = 'p-3 d-flex flex-column flex-grow-1 justify-content-between';

      var top = document.createElement('div');
      var badges = document.createElement('div');
      badges.className = 'd-flex flex-wrap gap-1 mb-2';
      var bCat = document.createElement('span');
      bCat.className = 'badge rounded-pill badge-value';
      bCat.textContent = d.categoryLabel;
      badges.appendChild(bCat);

      var bCity = document.createElement('span');
      bCity.className = 'badge bg-light text-dark border';
      bCity.textContent = d.cityName;
      badges.appendChild(bCity);

      if (d.matchesGateway) {
        var bHub = document.createElement('span');
        bHub.className = 'badge bg-success-subtle text-success-emphasis';
        bHub.textContent = 'Near Hospital Hub';
        badges.appendChild(bHub);
      }
      top.appendChild(badges);

      var title = document.createElement('h3');
      title.className = 'h6 fw-bold mb-1';
      title.textContent = d.name;
      top.appendChild(title);

      var summary = document.createElement('p');
      summary.className = 'small text-muted mb-2';
      summary.textContent = d.summary;
      top.appendChild(summary);
      body.appendChild(top);

      var actions = document.createElement('div');
      actions.className = 'd-flex flex-wrap gap-2 pt-2 border-top';

      var toggleBtn = document.createElement('button');
      toggleBtn.type = 'button';
      toggleBtn.className = 'btn btn-sm flex-grow-1 ex-toggle-dest-btn ' + (isSelected ? 'btn-success' : 'btn-primary');
      toggleBtn.setAttribute('data-slug', d.slug);
      toggleBtn.textContent = isSelected ? 'Added' : 'Add to Plan';

      var routeBtn = document.createElement('button');
      routeBtn.type = 'button';
      routeBtn.className = 'btn btn-outline-navy btn-sm ex-route-btn';
      routeBtn.setAttribute('data-lat', d.latitude);
      routeBtn.setAttribute('data-lon', d.longitude);
      routeBtn.setAttribute('data-name', d.name);
      routeBtn.textContent = 'Route';

      actions.appendChild(toggleBtn);
      actions.appendChild(routeBtn);
      body.appendChild(actions);
      card.appendChild(body);
      col.appendChild(card);
      destGrid.appendChild(col);
    });
    bindDestinationButtons();
  }

  function bindDestinationButtons() {
    document.querySelectorAll('.ex-toggle-dest-btn').forEach(function (btn) {
      btn.addEventListener('click', function () {
        var slug = btn.getAttribute('data-slug');
        var idx = state.selectedDestinations.indexOf(slug);
        if (idx === -1) {
          state.selectedDestinations.push(slug);
          btn.className = 'btn btn-success btn-sm flex-grow-1 ex-toggle-dest-btn';
          btn.textContent = 'Added';
        } else {
          state.selectedDestinations.splice(idx, 1);
          btn.className = 'btn btn-primary btn-sm flex-grow-1 ex-toggle-dest-btn';
          btn.textContent = 'Add to Plan';
        }
        if (selectedCountEl) selectedCountEl.textContent = state.selectedDestinations.length + ' selected';
        renderMapMarkers();
        recalculateBudget();
        buildDefaultItinerary();
      });
    });

    document.querySelectorAll('.ex-route-btn').forEach(function (btn) {
      btn.addEventListener('click', function () {
        var toLat = btn.getAttribute('data-lat');
        var toLon = btn.getAttribute('data-lon');
        var name = btn.getAttribute('data-name');
        if (routeBox) routeBox.textContent = (root.dataset.msgRouteChecking || 'Checking route to ') + name + '...';
        fetchJson('/api/explore/route?fromLat=' + encodeURIComponent(state.hospitalLat)
          + '&fromLon=' + encodeURIComponent(state.hospitalLon)
          + '&toLat=' + encodeURIComponent(toLat)
          + '&toLon=' + encodeURIComponent(toLon))
          .then(function (res) {
            if (!routeBox || !res) return;
            if (routeLayer) routeLayer.clearLayers();
            if (res.available) {
              routeBox.textContent = name + ': ' + res.distanceKm + ' km · ~' + res.durationMinutes + ' mins drive (' + res.message + ')';
              if (map && routeLayer && res.polylineLatLon && res.polylineLatLon.length) {
                var poly = window.L.polyline(res.polylineLatLon, { color: '#2563EB', weight: 4 });
                poly.addTo(routeLayer);
                map.fitBounds(poly.getBounds(), { padding: [30, 30] });
              }
            } else {
              routeBox.textContent = res.message || 'Route distance unavailable.';
            }
          });
      });
    });
  }

  function recalculateBudget() {
    var payload = {
      citySlug: state.citySlug,
      hospitalSlug: state.hospitalSlug,
      currency: currencySelect ? currencySelect.value : 'USD',
      budgetTier: state.budgetTier,
      accommodationTier: accomTierSelect ? accomTierSelect.value : state.budgetTier,
      travellers: parseInt((travellersInput || {}).value || '1', 10) || 1,
      companions: parseInt((companionsInput || {}).value || '0', 10) || 0,
      travelDays: parseInt((travelDaysInput || {}).value || '7', 10) || 7,
      destinationSlugs: state.selectedDestinations,
      overrides: state.overrides
    };

    fetchJson('/api/explore/budget', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(payload)
    }).then(function (res) {
      if (!res) return;
      state.latestBudget = res;
      var tConv = document.getElementById('ex-total-conv');
      var tInr = document.getElementById('ex-total-inr');
      var ppConv = document.getElementById('ex-per-person-conv');
      var dConv = document.getElementById('ex-daily-conv');
      if (tConv) tConv.textContent = res.totalRangeConverted;
      if (tInr) tInr.textContent = res.totalRangeInr;
      if (ppConv) ppConv.textContent = res.perPersonRangeConverted;
      if (dConv) dConv.textContent = res.dailyRangeConverted;

      // Update tier comparison cards
      document.querySelectorAll('.ex-tier-btn').forEach(function (btn) {
        var code = btn.getAttribute('data-tier');
        btn.classList.toggle('border-primary', code === state.budgetTier);
        var match = (res.tierComparisons || []).find(function (t) { return t.tierCode === code; });
        if (match) {
          var ce = btn.querySelector('.ex-tier-conv');
          var ie = btn.querySelector('.ex-tier-inr');
          if (ce) ce.textContent = match.formattedRangeConverted;
          if (ie) ie.textContent = match.formattedRangeInr;
        }
      });

      renderBreakdownTable(res.breakdown || []);
      renderBudgetChart(res.breakdown || []);
    });
  }

  function renderBreakdownTable(lines) {
    if (!breakdownBody) return;
    breakdownBody.innerHTML = '';
    lines.forEach(function (line) {
      var tr = document.createElement('tr');

      var tdLbl = document.createElement('td');
      var d1 = document.createElement('div');
      d1.className = 'fw-semibold small';
      d1.textContent = line.label;
      var d2 = document.createElement('div');
      d2.className = 'small text-muted';
      d2.textContent = line.assumptionNote;
      tdLbl.appendChild(d1);
      tdLbl.appendChild(d2);

      var tdMin = document.createElement('td');
      var inMin = document.createElement('input');
      inMin.type = 'number';
      inMin.min = '0';
      inMin.step = '100';
      inMin.className = 'form-control form-control-sm';
      inMin.style.width = '110px';
      inMin.value = line.minInr;

      var tdMax = document.createElement('td');
      var inMax = document.createElement('input');
      inMax.type = 'number';
      inMax.min = '0';
      inMax.step = '100';
      inMax.className = 'form-control form-control-sm';
      inMax.style.width = '110px';
      inMax.value = line.maxInr;

      function applyOverride() {
        var minV = parseInt(inMin.value || '0', 10) || 0;
        var maxV = Math.max(minV, parseInt(inMax.value || '0', 10) || minV);
        state.overrides[line.key] = { minInr: minV, maxInr: maxV };
        recalculateBudget();
      }
      inMin.addEventListener('change', applyOverride);
      inMax.addEventListener('change', applyOverride);
      tdMin.appendChild(inMin);
      tdMax.appendChild(inMax);

      var tdConv = document.createElement('td');
      tdConv.className = 'small fw-semibold text-primary text-nowrap';
      tdConv.textContent = line.formattedRangeConverted;

      tr.append(tdLbl, tdMin, tdMax, tdConv);
      breakdownBody.appendChild(tr);
    });
  }

  function renderBudgetChart(lines) {
    var canvas = document.getElementById('ex-budget-chart');
    if (!canvas || typeof window.Chart === 'undefined') return;
    var labels = lines.map(function (l) { return l.label; });
    var midVals = lines.map(function (l) { return Math.round((l.minConverted + l.maxConverted) / 2); });

    if (chart) chart.destroy();
    chart = new window.Chart(canvas.getContext('2d'), {
      type: 'doughnut',
      data: {
        labels: labels,
        datasets: [{
          data: midVals,
          backgroundColor: ['#172554', '#2563EB', '#3B82F6', '#C5A46D', '#16A34A', '#0EA5E9', '#64748B', '#94A3B8']
        }]
      },
      options: {
        responsive: true,
        plugins: { legend: { position: 'bottom' } }
      }
    });
  }

  function checkScheduleGuard() {
    var tStart = treatStartInput ? treatStartInput.value : '';
    var tEnd = treatEndInput ? treatEndInput.value : '';
    var isProvisional = !tStart || !tEnd;
    if (scheduleBadge) {
      scheduleBadge.textContent = isProvisional
        ? (root.dataset.msgProvisional || 'Provisional Schedule (medical dates pending)')
        : ('Medical Window Reserved: ' + tStart + ' → ' + tEnd);
    }

    fetchJson('/api/explore/validate-schedule', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        treatmentStartDate: tStart || null,
        treatmentEndDate: tEnd || null,
        sightseeingStartDate: (sightStartInput && sightStartInput.value) ? sightStartInput.value : null,
        sightseeingEndDate: null,
        days: state.itinerary
      })
    }).then(function (res) {
      if (!res || !scheduleWarning) return;
      if (res.hasConflicts && res.warnings && res.warnings.length) {
        scheduleWarning.textContent = res.warnings.join(' ');
        scheduleWarning.classList.remove('d-none');
      } else {
        scheduleWarning.classList.add('d-none');
      }
    });
  }

  function buildDefaultItinerary() {
    var tStart = (treatStartInput && treatStartInput.value) ? treatStartInput.value : null;
    var tEnd = (treatEndInput && treatEndInput.value) ? treatEndInput.value : null;
    var baseDays = [
      { dayNumber: 1, date: null, dayType: 'ARRIVAL', title: 'Arrival & accommodation check-in', destinationSlugs: [], accommodationNote: 'Rest near hospital', approximateDuration: 'Flexible', notes: 'Airport pickup', medicallyRestricted: false },
      { dayNumber: 2, date: tStart, dayType: 'MEDICAL_RESTRICTED', title: 'Hospital consultation / medical treatment', destinationSlugs: [], accommodationNote: 'Hospital / clinical schedule', approximateDuration: 'Full day', notes: 'No sightseeing scheduled during medical care.', medicallyRestricted: true },
      { dayNumber: 3, date: tEnd, dayType: 'RECOVERY_REST', title: 'Post-treatment rest & observation', destinationSlugs: [], accommodationNote: 'In-room recovery', approximateDuration: 'Rest day', notes: 'Follow treating doctor advice before any outing.', medicallyRestricted: true }
    ];
    var dayCounter = 4;
    state.selectedDestinations.forEach(function (slug) {
      baseDays.push({
        dayNumber: dayCounter++,
        date: null,
        dayType: 'OPTIONAL_SIGHTSEEING',
        title: 'Optional Visit: ' + slug,
        destinationSlugs: [slug],
        accommodationNote: 'Selected tier stay',
        approximateDuration: 'Half day (gentle pace)',
        notes: 'Optional — confirm with treating doctor first.',
        medicallyRestricted: false
      });
    });
    baseDays.push({
      dayNumber: dayCounter,
      date: null,
      dayType: 'DEPARTURE',
      title: 'Departure transfer to airport',
      destinationSlugs: [],
      accommodationNote: 'Check-out',
      approximateDuration: 'Flexible',
      notes: 'Fit-to-fly medical clearance recommended before departure.',
      medicallyRestricted: false
    });
    state.itinerary = baseDays;
    renderItinerary();
    checkScheduleGuard();
  }

  function renderItinerary() {
    if (!itineraryListEl) return;
    itineraryListEl.innerHTML = '';
    state.itinerary.forEach(function (day, idx) {
      day.dayNumber = idx + 1;
      var card = document.createElement('div');
      card.className = 'cj-card p-3 d-flex flex-column flex-md-row align-items-md-center justify-content-between gap-3'
        + (day.medicallyRestricted ? ' border-warning' : '');

      var info = document.createElement('div');
      var top = document.createElement('div');
      top.className = 'd-flex flex-wrap align-items-center gap-2 mb-1';
      var dayBadge = document.createElement('span');
      dayBadge.className = 'badge rounded-pill ' + (day.medicallyRestricted ? 'badge-premium' : 'badge-standard');
      dayBadge.textContent = 'Day ' + day.dayNumber + (day.date ? ' (' + day.date + ')' : '');
      top.appendChild(dayBadge);

      var title = document.createElement('span');
      title.className = 'fw-bold small';
      title.textContent = day.title;
      top.appendChild(title);

      var meta = document.createElement('div');
      meta.className = 'small text-muted';
      meta.textContent = [day.approximateDuration, day.notes].filter(Boolean).join(' · ');

      info.appendChild(top);
      info.appendChild(meta);

      var controls = document.createElement('div');
      controls.className = 'd-flex gap-1 flex-shrink-0';
      if (idx > 0) {
        var upBtn = document.createElement('button');
        upBtn.type = 'button';
        upBtn.className = 'btn btn-outline-navy btn-sm';
        upBtn.textContent = '↑';
        upBtn.addEventListener('click', function () {
          var tmp = state.itinerary[idx - 1];
          state.itinerary[idx - 1] = state.itinerary[idx];
          state.itinerary[idx] = tmp;
          renderItinerary();
        });
        controls.appendChild(upBtn);
      }
      if (idx < state.itinerary.length - 1) {
        var downBtn = document.createElement('button');
        downBtn.type = 'button';
        downBtn.className = 'btn btn-outline-navy btn-sm';
        downBtn.textContent = '↓';
        downBtn.addEventListener('click', function () {
          var tmp = state.itinerary[idx + 1];
          state.itinerary[idx + 1] = state.itinerary[idx];
          state.itinerary[idx] = tmp;
          renderItinerary();
        });
        controls.appendChild(downBtn);
      }
      var remBtn = document.createElement('button');
      remBtn.type = 'button';
      remBtn.className = 'btn btn-outline-danger btn-sm';
      remBtn.textContent = '×';
      remBtn.addEventListener('click', function () {
        state.itinerary.splice(idx, 1);
        renderItinerary();
      });
      controls.appendChild(remBtn);

      card.appendChild(info);
      card.appendChild(controls);
      itineraryListEl.appendChild(card);
    });
  }

  // Event bindings
  if (hospitalSelect) {
    hospitalSelect.addEventListener('change', function () {
      state.hospitalSlug = hospitalSelect.value;
      var opt = hospitalSelect.options[hospitalSelect.selectedIndex];
      var optCity = opt ? opt.getAttribute('data-city') : '';
      if (optCity && citySelect) {
        citySelect.value = optCity;
        state.citySlug = optCity;
      }
      refreshDestinationGrid();
    });
  }
  if (citySelect) {
    citySelect.addEventListener('change', function () {
      state.citySlug = citySelect.value;
      refreshDestinationGrid();
    });
  }
  if (categoryFilter) categoryFilter.addEventListener('change', refreshDestinationGrid);
  if (currencySelect) currencySelect.addEventListener('change', recalculateBudget);
  if (accomTierSelect) accomTierSelect.addEventListener('change', recalculateBudget);
  [travellersInput, companionsInput, travelDaysInput].forEach(function (inp) {
    if (inp) inp.addEventListener('change', recalculateBudget);
  });
  [treatStartInput, treatEndInput, sightStartInput].forEach(function (inp) {
    if (inp) inp.addEventListener('change', checkScheduleGuard);
  });

  document.querySelectorAll('.ex-tier-btn').forEach(function (btn) {
    btn.addEventListener('click', function () {
      state.budgetTier = btn.getAttribute('data-tier');
      recalculateBudget();
    });
  });

  var resetBtn = document.getElementById('ex-reset-overrides-btn');
  if (resetBtn) {
    resetBtn.addEventListener('click', function () {
      state.overrides = {};
      recalculateBudget();
    });
  }

  var addDayBtn = document.getElementById('ex-add-day-btn');
  if (addDayBtn) {
    addDayBtn.addEventListener('click', function () {
      state.itinerary.push({
        dayNumber: state.itinerary.length + 1,
        date: null,
        dayType: 'OPTIONAL_SIGHTSEEING',
        title: 'Optional Recovery / Light Excursion Day',
        destinationSlugs: [],
        accommodationNote: 'Selected tier stay',
        approximateDuration: 'Half day',
        notes: 'Confirm fitness with treating physician.',
        medicallyRestricted: false
      });
      renderItinerary();
    });
  }

  var regenBtn = document.getElementById('ex-generate-itinerary-btn');
  if (regenBtn) regenBtn.addEventListener('click', buildDefaultItinerary);

  if (loadStaysBtn) {
    loadStaysBtn.addEventListener('click', function () {
      if (!state.hospitalSlug) {
        if (routeBox) routeBox.textContent = 'Select a published hospital above to load Geoapify nearby stays on the map.';
        return;
      }
      fetchJson('/api/hospitals/' + encodeURIComponent(state.hospitalSlug) + '/nearby-stays?radiusKm=5')
        .then(function (res) {
          if (!res || !staysLayer) return;
          staysLayer.clearLayers();
          if (res.available && res.stays && res.stays.length) {
            res.stays.forEach(function (s) {
              if (s.latitude && s.longitude) {
                window.L.circleMarker([s.latitude, s.longitude], {
                  radius: 6, color: '#0F766E', fillColor: '#14B8A6', fillOpacity: 0.9, weight: 2
                }).bindPopup('<strong>' + s.name + '</strong>').addTo(staysLayer);
              }
            });
            if (routeBox) routeBox.textContent = 'Loaded ' + res.stays.length + ' nearby accommodation location(s) onto the map.';
          } else if (routeBox) {
            routeBox.textContent = res.message || 'Nearby accommodation data currently unavailable.';
          }
        });
    });
  }

  var applyQuoteBtn = document.getElementById('ex-apply-quote-btn');
  if (applyQuoteBtn) {
    applyQuoteBtn.addEventListener('click', function () {
      var prefs = [];
      document.querySelectorAll('.ex-pref-check:checked').forEach(function (cb) { prefs.push(cb.value); });
      var savedPlan = {
        exploreEnabled: true,
        primaryHospitalSlug: state.hospitalSlug,
        citySlug: state.citySlug,
        treatmentStartDate: treatStartInput ? treatStartInput.value : '',
        treatmentEndDate: treatEndInput ? treatEndInput.value : '',
        sightseeingStartDate: sightStartInput ? sightStartInput.value : '',
        travellerCount: parseInt((travellersInput || {}).value || '1', 10) || 1,
        companionCount: parseInt((companionsInput || {}).value || '0', 10) || 0,
        travelDays: parseInt((travelDaysInput || {}).value || '7', 10) || 7,
        accommodationTier: accomTierSelect ? accomTierSelect.value : 'STANDARD',
        budgetTier: state.budgetTier,
        selectedCurrency: currencySelect ? currencySelect.value : 'USD',
        travelPreferences: prefs.join(', '),
        selectedDestinations: state.selectedDestinations,
        estimatedMinInr: state.latestBudget ? state.latestBudget.totalMinInr : null,
        estimatedMaxInr: state.latestBudget ? state.latestBudget.totalMaxInr : null,
        estimatedPerPersonMinInr: state.latestBudget ? state.latestBudget.perPersonMinInr : null,
        estimatedPerPersonMaxInr: state.latestBudget ? state.latestBudget.perPersonMaxInr : null,
        estimatedDailyMinInr: state.latestBudget ? state.latestBudget.dailyMinInr : null,
        estimatedDailyMaxInr: state.latestBudget ? state.latestBudget.dailyMaxInr : null,
        breakdown: state.latestBudget ? state.latestBudget.breakdown : [],
        itinerary: state.itinerary
      };
      try {
        window.sessionStorage.setItem('cj_explore_plan', JSON.stringify(savedPlan));
      } catch (e) {}
      var qUrl = '/quote?explore=1';
      if (state.hospitalSlug) qUrl += '&hospital=' + encodeURIComponent(state.hospitalSlug);
      if (state.citySlug) qUrl += '&city=' + encodeURIComponent(state.citySlug);
      window.location.href = qUrl;
    });
  }

  initMap();
  bindDestinationButtons();
  buildDefaultItinerary();
  recalculateBudget();
})();
