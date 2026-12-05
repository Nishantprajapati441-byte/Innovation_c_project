// CareJourney India — City-First Admin Hospital Map Dashboard & Nearby Stays Inspector
(function () {
  var mapEl = document.getElementById('admin-hospitals-map');
  if (!mapEl) return;

  var allHospitals = Array.isArray(window.CJ_ADMIN_MAP_HOSPITALS) ? window.CJ_ADMIN_MAP_HOSPITALS : [];
  var filterForm = document.getElementById('am-filter-form');
  var citySearchInput = document.getElementById('am-city-search');
  var citySearchBtn = document.getElementById('am-city-search-btn');
  var cityClearBtn = document.getElementById('am-city-clear');
  var citySuggestionsEl = document.getElementById('am-city-suggestions');
  var cityLoadingEl = document.getElementById('am-city-loading');
  var cityErrorEl = document.getElementById('am-city-error');
  var searchInput = document.getElementById('am-search');

  var markerCountEl = document.getElementById('am-marker-count');
  var totalCountEl = document.getElementById('am-total-count');
  var publishedCountEl = document.getElementById('am-published-count');
  var draftCountEl = document.getElementById('am-draft-count');
  var missingCountEl = document.getElementById('am-missing-count');
  var emptyStateEl = document.getElementById('am-empty-state');
  var tableBodyEl = document.getElementById('am-table-body');

  var staysPanel = document.getElementById('am-stays-panel');
  var staysHospitalNameEl = document.getElementById('am-stays-hospital-name');
  var staysRadiusSelect = document.getElementById('am-stays-radius');
  var staysClearBtn = document.getElementById('am-stays-clear');
  var staysCacheBadgeEl = document.getElementById('am-stays-cache-badge');
  var staysPlaceholderEl = document.getElementById('am-stays-placeholder');
  var staysLoadingEl = document.getElementById('am-stays-loading');
  var staysErrorEl = document.getElementById('am-stays-error');
  var staysListEl = document.getElementById('am-stays-list');

  var map = null;
  var hospitalsLayer = null;
  var staysLayer = null;
  var cityFocusLayer = null;
  var markerById = {};
  var activeStayHospitalId = null;
  var selectedCityObj = null;
  var acDebounceTimer = null;

  function el(tag, className, text) {
    var node = document.createElement(tag);
    if (className) node.className = className;
    if (text !== undefined && text !== null) node.textContent = String(text);
    return node;
  }

  function parseValidCoords(h) {
    if (!h || !h.hasValidCoordinates) return null;
    if (h.latitude === null || h.latitude === undefined || h.longitude === null || h.longitude === undefined) {
      return null;
    }
    var lat = Number(h.latitude);
    var lon = Number(h.longitude);
    if (!Number.isFinite(lat) || !Number.isFinite(lon)) return null;
    if (lat < -90 || lat > 90 || lon < -180 || lon > 180) return null;
    return { lat: lat, lon: lon };
  }

  function statusName(h) {
    return h && h.status ? String(h.status) : 'DRAFT';
  }

  function categoryLabel(h) {
    if (!h || !h.category) return 'Value';
    if (h.category === 'PREMIUM') return 'Premium';
    if (h.category === 'STANDARD') return 'Standard';
    return 'Value';
  }

  function categoryBadgeClass(h) {
    if (h && h.category === 'PREMIUM') return 'badge rounded-pill badge-premium';
    if (h && h.category === 'STANDARD') return 'badge rounded-pill badge-standard';
    return 'badge rounded-pill badge-value';
  }

  function stayCategoryLabel(code) {
    if (code === 'HOTEL') return 'Hotel';
    if (code === 'GUEST_HOUSE') return 'Guest House';
    if (code === 'SERVICED_APARTMENT') return 'Serviced Apartment';
    return 'Accommodation';
  }

  function initMap() {
    if (typeof window.L === 'undefined') {
      mapEl.innerHTML = '';
      mapEl.appendChild(el('div', 'p-4 text-center small text-muted',
        'Interactive Leaflet map is unavailable offline. Use the hospital directory table below.'));
      return;
    }
    if (map) return;

    map = window.L.map(mapEl, { zoomControl: true }).setView([20.5937, 78.9629], 5);
    window.L.tileLayer('https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png', {
      maxZoom: 19,
      attribution: '&copy; OpenStreetMap contributors'
    }).addTo(map);

    cityFocusLayer = window.L.layerGroup().addTo(map);
    hospitalsLayer = window.L.layerGroup().addTo(map);
    staysLayer = window.L.layerGroup().addTo(map);

    if (typeof window.ResizeObserver !== 'undefined') {
      var ro = new window.ResizeObserver(function () {
        if (map) map.invalidateSize();
      });
      ro.observe(mapEl);
    }
    window.addEventListener('resize', function () {
      if (map) map.invalidateSize();
    });
  }

  function buildHospitalPopup(h, coords) {
    var box = el('div');
    box.appendChild(el('strong', 'd-block mb-1', h.name));
    box.appendChild(el('div', 'small text-muted mb-2', h.cityName + ' · ' + statusName(h)));
    box.appendChild(el('div', 'small text-muted mb-2', coords.lat.toFixed(5) + ', ' + coords.lon.toFixed(5)));

    var actions = el('div', 'd-flex flex-wrap gap-2');
    var editLink = el('a', 'btn btn-primary btn-sm text-white text-decoration-none', 'Edit Hospital');
    editLink.href = '/admin/hospitals/' + encodeURIComponent(h.id) + '/edit';
    actions.appendChild(editLink);

    var staysBtn = el('button', 'btn btn-outline-navy btn-sm', 'Inspect Stays');
    staysBtn.type = 'button';
    staysBtn.addEventListener('click', function () {
      inspectNearbyStays(h.id);
    });
    actions.appendChild(staysBtn);

    box.appendChild(actions);
    return box;
  }

  function buildStayPopup(stay) {
    var box = el('div');
    box.appendChild(el('strong', 'd-block mb-1', stay.name));
    box.appendChild(el('div', 'small text-primary fw-semibold', stayCategoryLabel(stay.categoryCode) + ' · ' + stay.distanceKm + ' km'));
    if (stay.address) {
      box.appendChild(el('div', 'small text-muted mt-1', stay.address));
    }
    if (stay.websiteUrl) {
      var link = el('a', 'small d-inline-block mt-1', 'Official Website');
      link.href = stay.websiteUrl;
      link.target = '_blank';
      link.rel = 'noopener noreferrer';
      box.appendChild(link);
    }
    return box;
  }

  function zoomToCityContext(cityObj) {
    if (!map || typeof window.L === 'undefined' || !cityObj) return;
    if (cityFocusLayer) cityFocusLayer.clearLayers();

    var lat = Number(cityObj.latitude);
    var lon = Number(cityObj.longitude);
    if (Number.isFinite(lat) && Number.isFinite(lon)) {
      window.L.circleMarker([lat, lon], {
        radius: 6, color: '#172554', fillColor: '#E0F2FE', fillOpacity: 0.7, weight: 2
      }).bindPopup('<strong>' + cityObj.displayName + '</strong>').addTo(cityFocusLayer);
    }

    var minLat = Number(cityObj.minLat);
    var maxLat = Number(cityObj.maxLat);
    var minLon = Number(cityObj.minLon);
    var maxLon = Number(cityObj.maxLon);
    if (Number.isFinite(minLat) && Number.isFinite(maxLat) && Number.isFinite(minLon) && Number.isFinite(maxLon)
        && minLat < maxLat && minLon < maxLon) {
      map.fitBounds([[minLat, minLon], [maxLat, maxLon]], { padding: [24, 24], maxZoom: 12 });
    } else if (Number.isFinite(lat) && Number.isFinite(lon)) {
      map.setView([lat, lon], 12);
    }
  }

  function getClientNameFilteredHospitals() {
    var q = searchInput ? searchInput.value.trim().toLowerCase() : '';
    if (!q) return allHospitals;
    return allHospitals.filter(function (h) {
      var hay = ((h.name || '') + ' ' + (h.cityName || '') + ' ' + (h.publicAddress || '')).toLowerCase();
      return hay.indexOf(q) !== -1;
    });
  }

  function renderDashboard(hospitals, skipMapRezoom) {
    var mapped = [];
    var publishedCount = 0;
    var draftCount = 0;
    var missingCount = 0;

    hospitals.forEach(function (h) {
      if (statusName(h) === 'PUBLISHED') publishedCount++;
      else draftCount++;
      var coords = parseValidCoords(h);
      if (coords) {
        mapped.push({ hospital: h, coords: coords });
      } else {
        missingCount++;
      }
    });

    if (markerCountEl) markerCountEl.textContent = String(mapped.length);
    if (totalCountEl) totalCountEl.textContent = String(hospitals.length);
    if (publishedCountEl) publishedCountEl.textContent = String(publishedCount);
    if (draftCountEl) draftCountEl.textContent = String(draftCount);
    if (missingCountEl) missingCountEl.textContent = String(missingCount);

    if (emptyStateEl) {
      emptyStateEl.classList.toggle('d-none', mapped.length > 0);
    }

    renderMapMarkers(mapped, skipMapRezoom);
    renderTable(hospitals);
  }

  function renderMapMarkers(mapped, skipMapRezoom) {
    markerById = {};
    if (!map || !hospitalsLayer || typeof window.L === 'undefined') return;
    hospitalsLayer.clearLayers();

    if (!mapped.length) {
      if (!skipMapRezoom && !selectedCityObj) {
        map.setView([20.5937, 78.9629], 5);
      }
      setTimeout(function () { map.invalidateSize(); }, 60);
      return;
    }

    var bounds = [];
    mapped.forEach(function (entry) {
      var h = entry.hospital;
      var c = entry.coords;
      var isPublished = statusName(h) === 'PUBLISHED';

      var marker = window.L.circleMarker([c.lat, c.lon], {
        radius: isPublished ? 9 : 8,
        color: isPublished ? '#172554' : '#334155',
        weight: 2,
        dashArray: isPublished ? null : '3,3',
        fillColor: isPublished ? '#2563EB' : '#94A3B8',
        fillOpacity: 0.9
      }).addTo(hospitalsLayer);

      marker.bindPopup(buildHospitalPopup(h, c));
      markerById[String(h.id)] = { marker: marker, coords: c };
      bounds.push([c.lat, c.lon]);
    });

    if (!skipMapRezoom) {
      if (bounds.length === 1) {
        map.setView(bounds[0], 13);
      } else {
        map.fitBounds(window.L.latLngBounds(bounds), { padding: [35, 35], maxZoom: 13 });
      }
    }
    setTimeout(function () { map.invalidateSize(); }, 60);
  }

  function renderTable(hospitals) {
    if (!tableBodyEl) return;
    tableBodyEl.innerHTML = '';

    if (!hospitals.length) {
      var emptyRow = el('tr');
      var td = el('td', 'text-center text-muted py-4', 'No hospitals match your selected city or search query.');
      td.colSpan = 6;
      emptyRow.appendChild(td);
      tableBodyEl.appendChild(emptyRow);
      return;
    }

    hospitals.forEach(function (h) {
      var tr = el('tr');

      var nameTd = el('td');
      nameTd.appendChild(el('div', 'fw-semibold', h.name));
      if (h.publicAddress) {
        nameTd.appendChild(el('div', 'small text-muted', h.publicAddress));
      }
      if (h.sampleData) {
        nameTd.appendChild(el('span', 'badge bg-warning text-dark mt-1', 'Sample'));
      }
      tr.appendChild(nameTd);

      tr.appendChild(el('td', 'small', h.cityName));

      var catTd = el('td');
      catTd.appendChild(el('span', categoryBadgeClass(h), categoryLabel(h)));
      tr.appendChild(catTd);

      var statusTd = el('td');
      var st = statusName(h);
      statusTd.appendChild(el('span', 'badge ' + (st === 'PUBLISHED' ? 'bg-primary' : 'bg-secondary'), st));
      tr.appendChild(statusTd);

      var coordTd = el('td', 'small');
      var coords = parseValidCoords(h);
      if (coords) {
        coordTd.textContent = coords.lat.toFixed(5) + ', ' + coords.lon.toFixed(5);
      } else {
        coordTd.appendChild(el('span', 'badge bg-warning text-dark', 'Missing'));
      }
      tr.appendChild(coordTd);

      var actTd = el('td');
      var btnGroup = el('div', 'd-flex flex-wrap gap-1');

      var editLink = el('a', 'btn btn-outline-navy btn-sm', 'Edit');
      editLink.href = '/admin/hospitals/' + encodeURIComponent(h.id) + '/edit';
      btnGroup.appendChild(editLink);

      if (coords) {
        var centerBtn = el('button', 'btn btn-outline-navy btn-sm am-btn-center', 'Center');
        centerBtn.type = 'button';
        centerBtn.addEventListener('click', function () {
          centerOnHospital(h.id);
        });
        btnGroup.appendChild(centerBtn);

        var staysBtn = el('button', 'btn btn-primary btn-sm am-btn-stays', 'Inspect Stays');
        staysBtn.type = 'button';
        staysBtn.addEventListener('click', function () {
          inspectNearbyStays(h.id);
        });
        btnGroup.appendChild(staysBtn);
      }

      actTd.appendChild(btnGroup);
      tr.appendChild(actTd);
      tableBodyEl.appendChild(tr);
    });
  }

  function centerOnHospital(hospitalId) {
    var rec = markerById[String(hospitalId)];
    if (!rec || !map) return;
    map.setView([rec.coords.lat, rec.coords.lon], 15);
    rec.marker.openPopup();
  }

  function hideCitySuggestions() {
    if (citySuggestionsEl) {
      citySuggestionsEl.innerHTML = '';
      citySuggestionsEl.classList.add('d-none');
    }
  }

  function selectCitySuggestion(cityObj) {
    selectedCityObj = cityObj;
    if (citySearchInput) citySearchInput.value = cityObj.name;
    hideCitySuggestions();
    zoomToCityContext(cityObj);
    fetchHospitalsForSelectedCity(cityObj);
  }

  function fetchHospitalsForSelectedCity(cityObj) {
    if (cityErrorEl) cityErrorEl.classList.add('d-none');
    if (cityLoadingEl) cityLoadingEl.classList.remove('d-none');

    var params = new URLSearchParams();
    if (cityObj && cityObj.name) params.set('city', cityObj.name);
    if (cityObj && cityObj.latitude !== undefined && cityObj.latitude !== null) params.set('lat', cityObj.latitude);
    if (cityObj && cityObj.longitude !== undefined && cityObj.longitude !== null) params.set('lon', cityObj.longitude);
    if (cityObj && cityObj.minLat !== undefined && cityObj.minLat !== null) params.set('minLat', cityObj.minLat);
    if (cityObj && cityObj.maxLat !== undefined && cityObj.maxLat !== null) params.set('maxLat', cityObj.maxLat);
    if (cityObj && cityObj.minLon !== undefined && cityObj.minLon !== null) params.set('minLon', cityObj.minLon);
    if (cityObj && cityObj.maxLon !== undefined && cityObj.maxLon !== null) params.set('maxLon', cityObj.maxLon);
    if (searchInput && searchInput.value.trim()) params.set('q', searchInput.value.trim());

    fetch('/admin/map/search?' + params.toString(), {
      method: 'GET',
      credentials: 'same-origin',
      headers: { Accept: 'application/json' }
    })
      .then(function (resp) {
        if (!resp.ok) throw new Error('HTTP ' + resp.status);
        return resp.json();
      })
      .then(function (data) {
        allHospitals = Array.isArray(data.hospitals) ? data.hospitals : [];
        clearStaysInspection();
        renderDashboard(allHospitals, Boolean(cityObj));
      })
      .catch(function () {
        if (cityErrorEl) {
          cityErrorEl.textContent = 'Unable to load hospitals for this city right now.';
          cityErrorEl.classList.remove('d-none');
        }
      })
      .finally(function () {
        if (cityLoadingEl) cityLoadingEl.classList.add('d-none');
      });
  }

  function loadCitySuggestions(queryText, autoPickFirst) {
    var trimmed = (queryText || '').trim();
    if (trimmed.length < 2) {
      hideCitySuggestions();
      return;
    }
    if (cityErrorEl) cityErrorEl.classList.add('d-none');

    fetch('/admin/map/cities/autocomplete?q=' + encodeURIComponent(trimmed), {
      method: 'GET',
      credentials: 'same-origin',
      headers: { Accept: 'application/json' }
    })
      .then(function (resp) {
        if (!resp.ok) throw new Error('HTTP ' + resp.status);
        return resp.json();
      })
      .then(function (items) {
        if (!Array.isArray(items) || !items.length) {
          hideCitySuggestions();
          if (autoPickFirst) {
            selectedCityObj = { name: trimmed };
            fetchHospitalsForSelectedCity(selectedCityObj);
          }
          return;
        }
        if (autoPickFirst) {
          selectCitySuggestion(items[0]);
          return;
        }
        if (!citySuggestionsEl) return;
        citySuggestionsEl.innerHTML = '';
        items.forEach(function (cityItem) {
          var btn = el('button', 'list-group-item list-group-item-action py-2 small text-start', cityItem.displayName || cityItem.name);
          btn.type = 'button';
          btn.addEventListener('click', function () {
            selectCitySuggestion(cityItem);
          });
          citySuggestionsEl.appendChild(btn);
        });
        citySuggestionsEl.classList.remove('d-none');
      })
      .catch(function () {
        hideCitySuggestions();
        if (cityErrorEl) {
          cityErrorEl.textContent = 'City autocomplete is currently unavailable.';
          cityErrorEl.classList.remove('d-none');
        }
      });
  }

  function clearStaysInspection() {
    activeStayHospitalId = null;
    if (staysLayer) staysLayer.clearLayers();
    if (staysListEl) staysListEl.innerHTML = '';
    if (staysHospitalNameEl) staysHospitalNameEl.textContent = 'Select a mapped hospital';
    if (staysClearBtn) staysClearBtn.classList.add('d-none');
    if (staysCacheBadgeEl) staysCacheBadgeEl.classList.add('d-none');
    if (staysErrorEl) staysErrorEl.classList.add('d-none');
    if (staysPlaceholderEl) staysPlaceholderEl.classList.remove('d-none');
  }

  function inspectNearbyStays(hospitalId) {
    if (!staysPanel) return;
    activeStayHospitalId = hospitalId;
    var radiusKm = staysRadiusSelect ? staysRadiusSelect.value : (staysPanel.dataset.defaultRadius || '5');

    var h = allHospitals.find(function (item) { return String(item.id) === String(hospitalId); });
    if (staysHospitalNameEl) {
      staysHospitalNameEl.textContent = h ? h.name : ('Hospital #' + hospitalId);
    }
    if (staysClearBtn) staysClearBtn.classList.remove('d-none');
    if (staysPlaceholderEl) staysPlaceholderEl.classList.add('d-none');
    if (staysErrorEl) staysErrorEl.classList.add('d-none');
    if (staysCacheBadgeEl) staysCacheBadgeEl.classList.add('d-none');
    if (staysListEl) staysListEl.innerHTML = '';
    if (staysLoadingEl) staysLoadingEl.classList.remove('d-none');

    fetch('/admin/map/hospitals/' + encodeURIComponent(hospitalId) + '/nearby-stays?radiusKm=' + encodeURIComponent(radiusKm), {
      method: 'GET',
      credentials: 'same-origin',
      headers: { Accept: 'application/json' }
    })
      .then(function (resp) {
        var contentType = resp.headers.get('content-type') || '';
        if (resp.redirected || contentType.indexOf('application/json') === -1) {
          throw new Error('Admin session expired. Please refresh and sign in again.');
        }
        if (!resp.ok) throw new Error('HTTP ' + resp.status);
        return resp.json();
      })
      .then(function (data) {
        if (!data || !data.available) {
          if (staysLayer) staysLayer.clearLayers();
          if (staysErrorEl) {
            staysErrorEl.textContent = (data && data.message)
              ? data.message
              : 'Nearby accommodation lookup is currently unavailable.';
            staysErrorEl.classList.remove('d-none');
          }
          return;
        }
        if (staysCacheBadgeEl) {
          staysCacheBadgeEl.textContent = data.cached ? 'Cached (PlacesCache)' : 'Live Geoapify';
          staysCacheBadgeEl.classList.remove('d-none');
        }
        renderStaysResults(data);
      })
      .catch(function (err) {
        if (staysLayer) staysLayer.clearLayers();
        if (staysErrorEl) {
          staysErrorEl.textContent = err && err.message ? err.message : 'Unable to load nearby stays.';
          staysErrorEl.classList.remove('d-none');
        }
      })
      .finally(function () {
        if (staysLoadingEl) staysLoadingEl.classList.add('d-none');
      });
  }

  function renderStaysResults(data) {
    if (!staysListEl) return;
    staysListEl.innerHTML = '';
    if (staysLayer) staysLayer.clearLayers();

    var stays = data.stays || [];
    if (!stays.length) {
      staysListEl.appendChild(el('div', 'alert alert-light border small mb-0',
        data.message || 'No nearby accommodation found within ' + data.radiusKm + ' km.'));
      centerOnHospital(activeStayHospitalId);
      return;
    }

    var bounds = [];
    if (data.hospitalLatitude !== null && data.hospitalLongitude !== null) {
      var hLat = Number(data.hospitalLatitude);
      var hLon = Number(data.hospitalLongitude);
      if (Number.isFinite(hLat) && Number.isFinite(hLon)) {
        bounds.push([hLat, hLon]);
      }
    }

    stays.forEach(function (stay) {
      var item = el('div', 'p-2 rounded border bg-light small');
      var top = el('div', 'd-flex justify-content-between align-items-start gap-2');
      top.appendChild(el('div', 'fw-semibold', stay.name));
      top.appendChild(el('span', 'badge bg-primary text-nowrap', stay.distanceKm + ' km'));
      item.appendChild(top);
      item.appendChild(el('div', 'text-muted mt-1',
        stayCategoryLabel(stay.categoryCode) + (stay.address ? ' · ' + stay.address : '')));

      var sLat = Number(stay.latitude);
      var sLon = Number(stay.longitude);
      if (map && staysLayer && typeof window.L !== 'undefined' && Number.isFinite(sLat) && Number.isFinite(sLon)) {
        bounds.push([sLat, sLon]);
        var stayMarker = window.L.circleMarker([sLat, sLon], {
          radius: 7,
          color: '#172554',
          weight: 2,
          fillColor: '#C5A46D',
          fillOpacity: 0.92
        }).addTo(staysLayer);
        stayMarker.bindPopup(buildStayPopup(stay));

        var rowActions = el('div', 'd-flex align-items-center justify-content-between gap-2 mt-1');
        var focusBtn = el('button', 'btn btn-link btn-sm p-0 text-decoration-none', 'Focus on map');
        focusBtn.type = 'button';
        focusBtn.addEventListener('click', function () {
          map.setView([sLat, sLon], 16);
          stayMarker.openPopup();
        });
        rowActions.appendChild(focusBtn);

        if (stay.websiteUrl) {
          var site = el('a', 'small text-decoration-none', 'Website');
          site.href = stay.websiteUrl;
          site.target = '_blank';
          site.rel = 'noopener noreferrer';
          rowActions.appendChild(site);
        }
        item.appendChild(rowActions);
      }
      staysListEl.appendChild(item);
    });

    if (map && typeof window.L !== 'undefined' && bounds.length > 1) {
      map.fitBounds(window.L.latLngBounds(bounds), { padding: [35, 35], maxZoom: 15 });
    }
  }

  if (citySearchInput) {
    citySearchInput.addEventListener('input', function () {
      clearTimeout(acDebounceTimer);
      acDebounceTimer = setTimeout(function () {
        loadCitySuggestions(citySearchInput.value, false);
      }, 300);
    });
    citySearchInput.addEventListener('keydown', function (ev) {
      if (ev.key === 'Enter') {
        ev.preventDefault();
        loadCitySuggestions(citySearchInput.value, true);
      }
    });
  }

  if (citySearchBtn) {
    citySearchBtn.addEventListener('click', function () {
      loadCitySuggestions(citySearchInput ? citySearchInput.value : '', true);
    });
  }

  if (cityClearBtn) {
    cityClearBtn.addEventListener('click', function () {
      selectedCityObj = null;
      if (citySearchInput) citySearchInput.value = '';
      if (cityFocusLayer) cityFocusLayer.clearLayers();
      hideCitySuggestions();
      fetchHospitalsForSelectedCity(null);
    });
  }

  if (filterForm) {
    filterForm.addEventListener('submit', function (ev) {
      ev.preventDefault();
      if (selectedCityObj || (citySearchInput && citySearchInput.value.trim())) {
        loadCitySuggestions(citySearchInput ? citySearchInput.value : '', true);
      } else {
        renderDashboard(getClientNameFilteredHospitals(), false);
      }
    });
  }

  if (searchInput) {
    searchInput.addEventListener('input', function () {
      renderDashboard(getClientNameFilteredHospitals(), true);
    });
  }

  if (staysClearBtn) {
    staysClearBtn.addEventListener('click', clearStaysInspection);
  }
  if (staysRadiusSelect) {
    staysRadiusSelect.addEventListener('change', function () {
      if (activeStayHospitalId !== null) {
        inspectNearbyStays(activeStayHospitalId);
      }
    });
  }

  document.addEventListener('click', function (ev) {
    if (citySuggestionsEl && citySearchInput && !citySuggestionsEl.contains(ev.target) && ev.target !== citySearchInput) {
      hideCitySuggestions();
    }
  });

  initMap();
  renderDashboard(allHospitals, false);
})();
