// CareJourney India — Admin Hospital Location Picker (server-side /api/locations/search + Leaflet preview)
(function () {
  var picker = document.getElementById('admin-location-picker');
  if (!picker) return;

  var fullAddressInput = document.getElementById('w-address');
  var searchInput = document.getElementById('lp-search-input');
  var useAddressBtn = document.getElementById('lp-use-address-btn');
  var searchBtn = document.getElementById('lp-search-btn');
  var clearBtn = document.getElementById('lp-clear-btn');
  var loadingEl = document.getElementById('lp-loading');
  var feedbackEl = document.getElementById('lp-feedback');
  var unsyncedWarnEl = document.getElementById('lp-unsynced-warn');
  var resultsEl = document.getElementById('lp-results');
  var formattedInput = document.getElementById('w-formatted-address');
  var latInput = document.getElementById('w-latitude');
  var lonInput = document.getElementById('w-longitude');
  var mapEl = document.getElementById('lp-map');
  var mapHintEl = document.getElementById('lp-map-hint');

  var map = null;
  var marker = null;
  var debounceTimer = null;
  var lastSearchedNormalized = '';
  var pendingSuggestion = null;
  var initialAddress = fullAddressInput ? fullAddressInput.value.trim() : '';

  function normalizeQuery(text) {
    return (text || '').trim().replace(/\s+/g, ' ');
  }

  function showFeedback(message, level) {
    feedbackEl.textContent = message;
    feedbackEl.className = 'alert alert-' + (level || 'info') + ' py-2 px-3 small mt-2 mb-0';
  }

  function hideFeedback() {
    feedbackEl.className = 'alert py-2 px-3 small mt-2 mb-0 d-none';
    feedbackEl.textContent = '';
  }

  function updateUnsyncedWarning() {
    if (!unsyncedWarnEl || !fullAddressInput) return;
    var addr = fullAddressInput.value.trim();
    var hasCoords = latInput.value.trim() !== '' && lonInput.value.trim() !== '';
    var shouldWarn = (addr !== '' && addr !== initialAddress && !hasCoords) || pendingSuggestion !== null;
    unsyncedWarnEl.classList.toggle('d-none', !shouldWarn);
  }

  function validCoordPair(latVal, lonVal) {
    var lat = parseFloat(latVal);
    var lon = parseFloat(lonVal);
    if (isNaN(lat) || isNaN(lon)) return null;
    if (lat < -90 || lat > 90 || lon < -180 || lon > 180) return null;
    return { lat: lat, lon: lon };
  }

  function initMapIfAvailable() {
    if (!mapEl) return;
    if (typeof window.L === 'undefined') {
      mapEl.innerHTML = '<div class="p-3 small text-muted">Map preview unavailable (Leaflet failed to load). Coordinates can still be entered manually.</div>';
      return;
    }
    if (map) return;

    var existing = validCoordPair(latInput.value, lonInput.value);
    var center = existing ? [existing.lat, existing.lon] : [20.5937, 78.9629];
    var zoom = existing ? 15 : 4;

    map = window.L.map(mapEl).setView(center, zoom);
    window.L.tileLayer('https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png', {
      maxZoom: 19,
      attribution: '&copy; OpenStreetMap contributors'
    }).addTo(map);

    if (existing) {
      placeOrMoveMarker(existing.lat, existing.lon, false);
    }

    map.on('click', function (evt) {
      applyManualCoordinates(evt.latlng.lat, evt.latlng.lng);
    });
  }

  function placeOrMoveMarker(lat, lon, pan) {
    if (!map || typeof window.L === 'undefined') return;
    if (!marker) {
      marker = window.L.marker([lat, lon], { draggable: true }).addTo(map);
      marker.on('dragend', function () {
        var pos = marker.getLatLng();
        applyManualCoordinates(pos.lat, pos.lng);
      });
    } else {
      marker.setLatLng([lat, lon]);
    }
    if (pan) {
      map.setView([lat, lon], Math.max(map.getZoom(), 15));
    }
  }

  function applyManualCoordinates(lat, lon) {
    var fixedLat = Number(lat).toFixed(7);
    var fixedLon = Number(lon).toFixed(7);
    latInput.value = fixedLat;
    lonInput.value = fixedLon;
    pendingSuggestion = null;
    placeOrMoveMarker(parseFloat(fixedLat), parseFloat(fixedLon), false);
    if (mapHintEl) {
      mapHintEl.textContent = 'Marker adjusted manually (' + fixedLat + ', ' + fixedLon + '). Save to keep these coordinates.';
    }
    updateUnsyncedWarning();
  }

  function clearSuggestions() {
    resultsEl.innerHTML = '';
    resultsEl.classList.add('d-none');
    pendingSuggestion = null;
    updateUnsyncedWarning();
  }

  function selectSuggestion(item) {
    formattedInput.value = item.formattedAddress || '';
    latInput.value = item.latitude !== null && item.latitude !== undefined ? String(item.latitude) : '';
    lonInput.value = item.longitude !== null && item.longitude !== undefined ? String(item.longitude) : '';
    if (fullAddressInput && fullAddressInput.value.trim() === '' && item.formattedAddress) {
      fullAddressInput.value = item.formattedAddress;
    }
    initialAddress = fullAddressInput ? fullAddressInput.value.trim() : '';
    clearSuggestions();
    hideFeedback();
    showFeedback('Location selected: ' + (item.formattedAddress || (latInput.value + ', ' + lonInput.value)), 'success');
    var coords = validCoordPair(latInput.value, lonInput.value);
    if (coords) {
      initMapIfAvailable();
      placeOrMoveMarker(coords.lat, coords.lon, true);
    }
    updateUnsyncedWarning();
  }

  function renderSuggestions(data) {
    resultsEl.innerHTML = '';
    var suggestions = (data && Array.isArray(data.suggestions) && data.suggestions.length)
      ? data.suggestions
      : (data && data.formattedAddress ? [{
          formattedAddress: data.formattedAddress,
          latitude: data.latitude,
          longitude: data.longitude
        }] : []);

    if (!suggestions.length) {
      pendingSuggestion = null;
      resultsEl.classList.add('d-none');
      showFeedback('No matching locations were returned for that query.', 'info');
      updateUnsyncedWarning();
      return 0;
    }

    pendingSuggestion = suggestions[0];

    suggestions.forEach(function (item, idx) {
      var row = document.createElement('div');
      row.className = 'list-group-item list-group-item-action d-flex flex-column flex-sm-row justify-content-between align-items-sm-center gap-2';

      var info = document.createElement('div');
      var title = document.createElement('div');
      title.className = 'small fw-semibold d-flex align-items-center gap-2';

      var numBadge = document.createElement('span');
      numBadge.className = 'badge bg-primary-subtle text-primary-emphasis';
      numBadge.textContent = '#' + (idx + 1);
      title.appendChild(numBadge);
      title.appendChild(document.createTextNode(item.formattedAddress || 'Matched Location'));

      var coordsText = document.createElement('div');
      coordsText.className = 'small text-muted';
      coordsText.textContent = 'Lat: ' + item.latitude + ', Lon: ' + item.longitude;

      info.appendChild(title);
      info.appendChild(coordsText);

      var selectBtn = document.createElement('button');
      selectBtn.type = 'button';
      selectBtn.className = 'btn btn-sm btn-success flex-shrink-0';
      selectBtn.textContent = 'Select';
      selectBtn.addEventListener('click', function () {
        selectSuggestion(item);
      });

      row.appendChild(info);
      row.appendChild(selectBtn);
      resultsEl.appendChild(row);
    });

    resultsEl.classList.remove('d-none');
    updateUnsyncedWarning();
    return suggestions.length;
  }

  function performSearch(queryText, force) {
    var normalized = normalizeQuery(queryText);
    if (normalized.length < 3) {
      clearSuggestions();
      showFeedback('Please enter at least 3 characters to search for an address.', 'warning');
      return;
    }
    if (!force && normalized.toLowerCase() === lastSearchedNormalized.toLowerCase()) {
      return;
    }

    lastSearchedNormalized = normalized;
    hideFeedback();
    clearSuggestions();
    loadingEl.classList.remove('d-none');
    searchBtn.disabled = true;

    fetch('/api/locations/search?address=' + encodeURIComponent(normalized), {
      method: 'GET',
      credentials: 'same-origin',
      headers: { 'Accept': 'application/json' }
    })
      .then(function (resp) {
        var contentType = resp.headers.get('content-type') || '';
        if (resp.redirected || contentType.indexOf('application/json') === -1) {
          throw new Error('Admin session expired. Please refresh and sign in again.');
        }
        return resp.json().then(function (body) {
          return { status: resp.status, body: body };
        });
      })
      .then(function (res) {
        if (res.body && res.body.success) {
          var count = renderSuggestions(res.body);
          if (count > 0) {
            showFeedback(count + ' location suggestion' + (count > 1 ? 's' : '') + ' found. Choose one below or fine-tune the map pin manually.', 'info');
          }
        } else {
          var errMsg = (res.body && res.body.error) ? res.body.error : 'No matching location found.';
          var level = res.status === 400 ? 'warning' : (res.status >= 500 ? 'danger' : 'info');
          showFeedback(errMsg, level);
        }
      })
      .catch(function (err) {
        lastSearchedNormalized = '';
        showFeedback(err && err.message ? err.message : 'Unable to reach location lookup service.', 'danger');
      })
      .finally(function () {
        loadingEl.classList.add('d-none');
        searchBtn.disabled = false;
      });
  }

  function clearLocation() {
    searchInput.value = '';
    formattedInput.value = '';
    latInput.value = '';
    lonInput.value = '';
    lastSearchedNormalized = '';
    clearSuggestions();
    hideFeedback();
    if (marker && map) {
      map.removeLayer(marker);
      marker = null;
      map.setView([20.5937, 78.9629], 4);
    }
    if (mapHintEl) {
      mapHintEl.textContent = 'Select a search result, click on the map, or drag the pin to fine-tune coordinates manually.';
    }
    updateUnsyncedWarning();
  }

  searchBtn.addEventListener('click', function () {
    performSearch(searchInput.value, true);
  });

  if (useAddressBtn && fullAddressInput) {
    useAddressBtn.addEventListener('click', function () {
      searchInput.value = fullAddressInput.value.trim();
      performSearch(searchInput.value, true);
    });
  }

  clearBtn.addEventListener('click', clearLocation);

  searchInput.addEventListener('keydown', function (evt) {
    if (evt.key === 'Enter') {
      evt.preventDefault();
      performSearch(searchInput.value, true);
    }
  });

  searchInput.addEventListener('input', function () {
    clearTimeout(debounceTimer);
    var val = normalizeQuery(searchInput.value);
    if (val.length >= 5) {
      debounceTimer = setTimeout(function () {
        performSearch(val, false);
      }, 600);
    }
  });

  if (fullAddressInput) {
    fullAddressInput.addEventListener('input', updateUnsyncedWarning);
  }

  function onManualCoordEdit() {
    pendingSuggestion = null;
    updateUnsyncedWarning();
    var latRaw = latInput.value.trim();
    var lonRaw = lonInput.value.trim();
    if (latRaw === '' && lonRaw === '') {
      hideFeedback();
      if (marker && map) {
        map.removeLayer(marker);
        marker = null;
      }
      return;
    }
    if (latRaw !== '' && lonRaw !== '') {
      var pair = validCoordPair(latRaw, lonRaw);
      if (!pair) {
        showFeedback('Latitude must be between -90 and 90, and Longitude between -180 and 180.', 'warning');
      } else {
        hideFeedback();
        initMapIfAvailable();
        placeOrMoveMarker(pair.lat, pair.lon, true);
      }
    }
  }

  latInput.addEventListener('change', onManualCoordEdit);
  lonInput.addEventListener('change', onManualCoordEdit);

  initMapIfAvailable();
  if (searchInput.value === '' && formattedInput.value.trim() !== '') {
    searchInput.value = formattedInput.value.trim();
  }

  // Ensure Leaflet re-measures tiles when Step 1 is displayed
  picker.addEventListener('carejourney:stepShown', function () {
    if (map) {
      setTimeout(function () { map.invalidateSize(); }, 50);
    }
  });
})();
