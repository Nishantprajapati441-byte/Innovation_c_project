// CareJourney India — City-first Hospital Finder, Synchronized Map, Live Geoapify Discovery, Comparison & Tourism
(function () {
  var root = document.getElementById('finder-root');
  if (!root) return;

  var citySearchInput = document.getElementById('finder-city-search');
  var citySearchBtn = document.getElementById('finder-city-search-btn');
  var citySuggestionsEl = document.getElementById('finder-city-suggestions');
  var hospitalSearchInput = document.getElementById('finder-hospital-search');
  var citySelect = document.getElementById('finder-city');
  var treatmentSelect = document.getElementById('finder-treatment');
  var categorySelect = document.getElementById('finder-category');

  var gateEl = document.getElementById('finder-gate');
  var statusEl = document.getElementById('finder-status');
  var resultsEl = document.getElementById('finder-results');
  var verifiedCountEl = document.getElementById('finder-verified-count');
  var cityHeadingEl = document.getElementById('finder-city-heading');
  var tableHeadEl = document.getElementById('finder-table-head');
  var tableBodyEl = document.getElementById('finder-table-body');
  var transplantNoticeEl = document.getElementById('finder-transplant-notice');
  var cardsEl = document.getElementById('finder-cards');

  var extSectionEl = document.getElementById('finder-external-results');
  var extCountEl = document.getElementById('finder-external-count');
  var extCacheBadgeEl = document.getElementById('finder-external-cache-badge');
  var extErrorEl = document.getElementById('finder-external-error');
  var extCardsEl = document.getElementById('finder-external-cards');

  var compSection = document.getElementById('comparison-section');
  var compTitle = document.getElementById('comparison-title');
  var compSavings = document.getElementById('comparison-savings');
  var compHomeLabel = document.getElementById('comp-home-label');
  var compHomePrice = document.getElementById('comp-home-price');
  var compIndiaPrice = document.getElementById('comp-india-price');
  var compIndiaBar = document.getElementById('comp-india-bar');

  var tourismSection = document.getElementById('tourism-section');
  var tourismInCity = document.getElementById('tourism-in-city');
  var tourismOutCity = document.getElementById('tourism-out-city');
  var tourismStays = document.getElementById('tourism-stays');

  var mapToggleBtn = document.getElementById('finder-map-toggle');
  var mapToggleLabel = document.getElementById('finder-map-toggle-label');
  var listFocusBtn = document.getElementById('finder-list-focus-btn');
  var mapPanel = document.getElementById('finder-map-panel');
  var mapEl = document.getElementById('finder-map');
  var mapEmptyEl = document.getElementById('finder-map-empty');

  var finderMap = null;
  var verifiedLayer = null;
  var externalLayer = null;
  var markerByKey = {};
  var latestVerified = [];
  var latestExternal = [];
  var selectedCityContext = null;
  var acTimer = null;
  var hospSearchTimer = null;

  function el(tag, className, text) {
    var node = document.createElement(tag);
    if (className) node.className = className;
    if (text !== undefined && text !== null) node.textContent = String(text);
    return node;
  }

  function categoryBadgeClass(code) {
    if (code === 'PREMIUM') return 'badge rounded-pill badge-premium';
    if (code === 'STANDARD') return 'badge rounded-pill badge-standard';
    return 'badge rounded-pill badge-value';
  }

  function initDefaultMap() {
    if (!mapEl || typeof window.L === 'undefined' || finderMap) return;
    finderMap = window.L.map(mapEl, { zoomControl: true }).setView([22.5937, 78.9629], 5);
    window.L.tileLayer('https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png', {
      maxZoom: 19,
      attribution: '&copy; OpenStreetMap contributors'
    }).addTo(finderMap);
    verifiedLayer = window.L.layerGroup().addTo(finderMap);
    externalLayer = window.L.layerGroup().addTo(finderMap);
    setTimeout(function () { if (finderMap) finderMap.invalidateSize(); }, 80);
  }

  function highlightSyncedItem(key, shouldScrollCard) {
    document.querySelectorAll('.cj-sync-card').forEach(function (c) {
      var match = c.getAttribute('data-hosp-key') === key;
      c.classList.toggle('border-primary', match);
      c.classList.toggle('shadow', match);
      if (match && shouldScrollCard) {
        c.scrollIntoView({ behavior: 'smooth', block: 'nearest' });
      }
    });
    var markerInfo = markerByKey[key];
    if (markerInfo && finderMap) {
      finderMap.setView([markerInfo.lat, markerInfo.lon], Math.max(finderMap.getZoom(), 14));
      markerInfo.marker.openPopup();
    }
  }

  function renderSynchronizedMap(verifiedHospitals, externalHospitals, cityCtx) {
    initDefaultMap();
    if (!finderMap || !verifiedLayer || !externalLayer) return;

    verifiedLayer.clearLayers();
    externalLayer.clearLayers();
    markerByKey = {};

    var bounds = [];

    (verifiedHospitals || []).forEach(function (h) {
      var la = parseFloat(h.latitude);
      var lo = parseFloat(h.longitude);
      if (h.latitude === null || h.longitude === null || !Number.isFinite(la) || !Number.isFinite(lo)) return;
      bounds.push([la, lo]);
      var key = 'cj:' + h.slug;
      var marker = window.L.circleMarker([la, lo], {
        radius: 9, color: '#172554', weight: 2, fillColor: '#2563EB', fillOpacity: 0.92
      }).addTo(verifiedLayer);

      var popup = el('div');
      popup.appendChild(el('strong', 'd-block mb-1', h.name));
      popup.appendChild(el('span', h.dataSource === 'DEMO' ? 'badge bg-warning text-dark mb-1' : 'badge rounded-pill badge-standard mb-1',
        h.dataSource === 'DEMO' ? (root.dataset.msgDemo || 'Demo Data') : 'CareJourney Verified'));
      if (h.locality || h.cityName) {
        popup.appendChild(el('div', 'small fw-semibold', [h.locality, h.cityName].filter(Boolean).join(', ')));
      }
      if (h.address) popup.appendChild(el('div', 'small text-muted mb-1', h.address));
      var link = el('a', 'small fw-semibold text-decoration-none d-inline-block', root.dataset.msgViewDetails || 'Details');
      link.href = '/hospitals/' + encodeURIComponent(h.slug);
      popup.appendChild(link);

      marker.bindPopup(popup);
      marker.on('click', function () { highlightSyncedItem(key, true); });
      markerByKey[key] = { marker: marker, lat: la, lon: lo };
    });

    (externalHospitals || []).forEach(function (d) {
      var la = parseFloat(d.latitude);
      var lo = parseFloat(d.longitude);
      if (!Number.isFinite(la) || !Number.isFinite(lo)) return;
      bounds.push([la, lo]);
      var key = 'ext:' + d.placeId;
      var marker = window.L.circleMarker([la, lo], {
        radius: 8, color: '#172554', weight: 2, fillColor: '#C5A46D', fillOpacity: 0.9
      }).addTo(externalLayer);

      var popup = el('div');
      popup.appendChild(el('strong', 'd-block mb-1', d.name));
      popup.appendChild(el('span', 'badge rounded-pill badge-premium mb-1', 'External Place Data'));
      if (d.address) popup.appendChild(el('div', 'small text-muted mb-1', d.address));
      if (d.phone) popup.appendChild(el('div', 'small text-muted', d.phone));

      marker.bindPopup(popup);
      marker.on('click', function () { highlightSyncedItem(key, true); });
      markerByKey[key] = { marker: marker, lat: la, lon: lo };
    });

    if (cityCtx && Number.isFinite(Number(cityCtx.minLat)) && Number.isFinite(Number(cityCtx.maxLat))
        && Number.isFinite(Number(cityCtx.minLon)) && Number.isFinite(Number(cityCtx.maxLon))
        && Number(cityCtx.minLat) < Number(cityCtx.maxLat)) {
      finderMap.fitBounds([[Number(cityCtx.minLat), Number(cityCtx.minLon)], [Number(cityCtx.maxLat), Number(cityCtx.maxLon)]],
        { padding: [25, 25], maxZoom: 13 });
    } else if (bounds.length === 1) {
      finderMap.setView(bounds[0], 13);
    } else if (bounds.length > 1) {
      finderMap.fitBounds(window.L.latLngBounds(bounds), { padding: [32, 32], maxZoom: 13 });
    } else if (cityCtx && Number.isFinite(Number(cityCtx.latitude)) && Number.isFinite(Number(cityCtx.longitude))) {
      finderMap.setView([Number(cityCtx.latitude), Number(cityCtx.longitude)], 12);
    }

    if (mapEmptyEl) {
      var hasCity = Boolean((citySelect && citySelect.value) || selectedCityContext);
      mapEmptyEl.classList.toggle('d-none', !hasCity || bounds.length > 0);
    }
    setTimeout(function () { finderMap.invalidateSize(); }, 60);
  }

  function showGate() {
    gateEl.classList.remove('d-none');
    resultsEl.classList.add('d-none');
    if (extSectionEl) extSectionEl.classList.add('d-none');
    compSection.classList.add('d-none');
    tourismSection.classList.add('d-none');
    statusEl.classList.add('d-none');
    renderSynchronizedMap([], [], null);
  }

  function runCityDiscovery(cityQuery, cityCtx) {
    gateEl.classList.add('d-none');
    statusEl.textContent = root.dataset.msgLoading || 'Loading hospitals...';
    statusEl.className = 'alert cj-card p-3 mb-4';
    statusEl.classList.remove('d-none');

    var discoverParams = new URLSearchParams();
    if (cityQuery) discoverParams.set('city', cityQuery);
    if (cityCtx && cityCtx.latitude !== undefined) discoverParams.set('lat', cityCtx.latitude);
    if (cityCtx && cityCtx.longitude !== undefined) discoverParams.set('lon', cityCtx.longitude);
    if (treatmentSelect && treatmentSelect.value) discoverParams.set('treatment', treatmentSelect.value);
    if (categorySelect && categorySelect.value) discoverParams.set('category', categorySelect.value);
    if (hospitalSearchInput && hospitalSearchInput.value.trim()) discoverParams.set('q', hospitalSearchInput.value.trim());
    if (root.dataset.currency) discoverParams.set('currency', root.dataset.currency);

    fetch('/api/hospitals/discover?' + discoverParams.toString(), { headers: { Accept: 'application/json' } })
      .then(function (r) { return r.ok ? r.json() : null; })
      .then(function (disc) {
        statusEl.classList.add('d-none');
        if (!disc) return;

        var activeSlug = (citySelect && citySelect.value) || (cityCtx && cityCtx.careJourneyCitySlug) || '';
        latestVerified = disc.verifiedHospitals || [];
        latestExternal = disc.discoveredHospitals || [];

        if (cityHeadingEl) {
          cityHeadingEl.textContent = (disc.cityName || cityQuery) + ' (' + latestVerified.length + ' verified · ' + latestExternal.length + ' external)';
        }

        if (activeSlug) {
          loadVerifiedDetails(activeSlug, disc, cityCtx);
        } else {
          resultsEl.classList.add('d-none');
          compSection.classList.add('d-none');
          tourismSection.classList.add('d-none');
          renderExternalHospitals(disc);
          renderSynchronizedMap([], latestExternal, {
            latitude: disc.cityLatitude,
            longitude: disc.cityLongitude,
            minLat: disc.minLat,
            maxLat: disc.maxLat,
            minLon: disc.minLon,
            maxLon: disc.maxLon
          });
        }
      })
      .catch(function () {
        statusEl.textContent = root.dataset.msgError || 'Unable to load hospitals right now.';
        statusEl.className = 'alert cj-alert-error p-3 mb-4';
        statusEl.classList.remove('d-none');
      });
  }

  function loadVerifiedDetails(citySlug, discoverPayload, cityCtx) {
    var params = new URLSearchParams();
    params.set('city', citySlug);
    if (treatmentSelect && treatmentSelect.value) params.set('treatment', treatmentSelect.value);
    if (categorySelect && categorySelect.value) params.set('category', categorySelect.value);
    if (hospitalSearchInput && hospitalSearchInput.value.trim()) params.set('q', hospitalSearchInput.value.trim());
    if (root.dataset.currency) params.set('currency', root.dataset.currency);

    fetch('/api/hospitals?' + params.toString(), { headers: { Accept: 'application/json' } })
      .then(function (r) { return r.ok ? r.json() : null; })
      .then(function (data) {
        if (data) {
          latestVerified = data.hospitals || [];
          renderVerifiedResults(data);
        }
        renderExternalHospitals(discoverPayload);
        renderSynchronizedMap(latestVerified, latestExternal, discoverPayload ? {
          latitude: discoverPayload.cityLatitude,
          longitude: discoverPayload.cityLongitude,
          minLat: discoverPayload.minLat,
          maxLat: discoverPayload.maxLat,
          minLon: discoverPayload.minLon,
          maxLon: discoverPayload.maxLon
        } : cityCtx);
      });
  }

  function renderVerifiedResults(data) {
    resultsEl.classList.remove('d-none');
    if (verifiedCountEl) verifiedCountEl.textContent = String((data.hospitals || []).length);

    if (transplantNoticeEl) {
      if (data.hasTransplantSelected && data.transplantNotice) {
        transplantNoticeEl.textContent = data.transplantNotice;
        transplantNoticeEl.classList.remove('d-none');
      } else {
        transplantNoticeEl.classList.add('d-none');
      }
    }

    tableHeadEl.innerHTML = '';
    tableHeadEl.appendChild(el('th', 'text-nowrap', 'Hospital'));
    tableHeadEl.appendChild(el('th', 'text-nowrap', 'Category'));
    tableHeadEl.appendChild(el('th', 'text-nowrap', 'Accreditation'));
    (data.treatments || []).forEach(function (t) {
      tableHeadEl.appendChild(el('th', (t.selected ? 'cj-price-highlight ' : '') + 'text-nowrap', t.name));
    });

    tableBodyEl.innerHTML = '';
    if (!data.hospitals || !data.hospitals.length) {
      var emptyRow = el('tr');
      var td = el('td', 'text-center py-4', root.dataset.msgEmpty || 'No verified CareJourney hospitals match your filters.');
      td.colSpan = 3 + (data.treatments || []).length;
      emptyRow.appendChild(td);
      tableBodyEl.appendChild(emptyRow);
    } else {
      data.hospitals.forEach(function (h) {
        var tr = el('tr');
        var nameTd = el('td');
        var link = el('a', 'fw-semibold text-decoration-none', h.name);
        link.href = '/hospitals/' + encodeURIComponent(h.slug);
        nameTd.appendChild(link);
        tr.appendChild(nameTd);

        var catTd = el('td');
        if (h.metricsVerified && h.category) {
          catTd.appendChild(el('span', categoryBadgeClass(h.categoryCode), h.category));
        } else {
          catTd.appendChild(el('span', 'badge bg-light text-dark border', h.dataSource === 'DEMO' ? (root.dataset.msgDemo || 'Demo Data') : 'Unverified'));
        }
        tr.appendChild(catTd);
        tr.appendChild(el('td', 'small', h.accreditations.length ? h.accreditations.join(', ') : '—'));

        h.prices.forEach(function (p, idx) {
          var isSelected = data.treatments[idx] && data.treatments[idx].selected;
          var pTd = el('td', (isSelected ? 'cj-price-highlight ' : '') + 'text-nowrap');
          pTd.appendChild(el('div', 'fw-bold', p.formattedConverted));
          if (p.formattedInr) pTd.appendChild(el('div', 'small text-muted', p.formattedInr));
          if (p.priceOnRequest) {
            var rq = el('a', 'btn btn-outline-navy btn-sm mt-1', root.dataset.msgRequestQuote || 'Request quote');
            rq.href = '/quote?hospital=' + encodeURIComponent(h.slug) + '&treatment=' + encodeURIComponent(p.treatmentSlug);
            pTd.appendChild(rq);
          }
          tr.appendChild(pTd);
        });
        tableBodyEl.appendChild(tr);
      });
    }

    cardsEl.innerHTML = '';
    (data.hospitals || []).forEach(function (h) {
      var col = el('div', 'col-md-6 col-lg-4');
      var card = el('div', 'cj-card cj-card-hover cj-sync-card h-100 overflow-hidden d-flex flex-column');
      var key = 'cj:' + h.slug;
      card.setAttribute('data-hosp-key', key);
      card.addEventListener('click', function (ev) {
        if (ev.target.tagName !== 'A') highlightSyncedItem(key, false);
      });

      if (h.coverPhoto) {
        var img = document.createElement('img');
        img.src = h.coverPhoto;
        img.alt = h.name;
        img.className = 'w-100';
        img.style.height = '180px';
        img.style.objectFit = 'cover';
        card.appendChild(img);
      }

      var body = el('div', 'p-4 d-flex flex-column flex-grow-1 justify-content-between');
      var top = el('div');

      var badgesRow = el('div', 'd-flex flex-wrap align-items-center justify-content-between gap-2 mb-2');
      if (h.metricsVerified && h.category) {
        badgesRow.appendChild(el('span', categoryBadgeClass(h.categoryCode), h.category));
      } else {
        badgesRow.appendChild(el('span', 'badge bg-light text-dark border', root.dataset.msgViewDetails ? 'CareJourney Record' : 'Record'));
      }
      if (h.dataSource === 'DEMO') {
        badgesRow.appendChild(el('span', 'badge bg-warning text-dark', root.dataset.msgDemo || 'Demo Data'));
      } else if (h.sampleData) {
        badgesRow.appendChild(el('span', 'badge bg-light text-dark border', root.dataset.msgSample || 'Sample Data'));
      }
      top.appendChild(badgesRow);

      var title = el('h3', 'h5 fw-bold mb-1');
      var titleLink = el('a', 'text-decoration-none text-reset', h.name);
      titleLink.href = '/hospitals/' + encodeURIComponent(h.slug);
      title.appendChild(titleLink);
      top.appendChild(title);

      if (h.locality || h.cityName) {
        var locLine = el('div', 'small fw-semibold text-primary mb-1', [h.locality, h.cityName].filter(Boolean).join(', '));
        top.appendChild(locLine);
      }
      if (h.address) {
        top.appendChild(el('div', 'small text-muted mb-2', h.address));
      }

      if (h.metricsVerified && (h.rating !== null || h.beds !== null)) {
        var meta = el('div', 'small mb-3 d-flex align-items-center gap-3');
        if (h.rating !== null && h.rating !== undefined) {
          var ratingSpan = el('span', 'fw-semibold');
          ratingSpan.appendChild(el('i', 'bi bi-star-fill cj-gold-icon me-1'));
          ratingSpan.appendChild(document.createTextNode(String(h.rating)));
          meta.appendChild(ratingSpan);
        }
        if (h.beds !== null && h.beds !== undefined) {
          meta.appendChild(el('span', 'text-muted', h.beds + ' ' + (root.dataset.msgBeds || 'beds')));
        }
        top.appendChild(meta);
      }

      var tagsWrap = el('div', 'd-flex flex-wrap gap-1 mb-3');
      (h.facilities || []).forEach(function (f) {
        tagsWrap.appendChild(el('span', f.highlighted ? 'badge border border-primary bg-light text-primary' : 'badge bg-light text-dark border', f.label));
      });
      top.appendChild(tagsWrap);
      body.appendChild(top);

      var actions = el('div', 'd-flex gap-2 pt-2');
      var quoteLink = el('a', 'btn btn-primary btn-sm flex-grow-1', root.dataset.msgRequestQuote || 'Request quote');
      var qUrl = '/quote?hospital=' + encodeURIComponent(h.slug);
      if (treatmentSelect && treatmentSelect.value) qUrl += '&treatment=' + encodeURIComponent(treatmentSelect.value);
      quoteLink.href = qUrl;

      var detailLink = el('a', 'btn btn-outline-navy btn-sm', root.dataset.msgViewDetails || 'Details');
      detailLink.href = '/hospitals/' + encodeURIComponent(h.slug);
      actions.appendChild(quoteLink);
      actions.appendChild(detailLink);
      body.appendChild(actions);

      card.appendChild(body);
      col.appendChild(card);
      cardsEl.appendChild(col);
    });

    if (data.comparison) {
      compSection.classList.remove('d-none');
      compTitle.textContent = data.comparison.treatmentName + ' — ' + data.comparison.regionLabel + ' vs. India';
      compSavings.textContent = 'You save ' + data.comparison.savingsPercent + '%';
      compHomeLabel.textContent = data.comparison.regionLabel;
      compHomePrice.textContent = data.comparison.homeCostFormatted + ' (' + data.comparison.homeCostInrFormatted + ')';
      compIndiaPrice.textContent = data.comparison.indiaCheapestFormatted + ' (' + data.comparison.indiaCheapestInrFormatted + ')';
      compIndiaBar.style.width = Math.max(8, 100 - data.comparison.savingsPercent) + '%';
    } else {
      compSection.classList.add('d-none');
    }

    if (data.tourism && tourismSection) {
      tourismSection.classList.remove('d-none');
      renderTourList(tourismInCity, data.tourism.inCityTours || []);
      renderTourList(tourismOutCity, data.tourism.outOfCityTours || []);
      renderStayList(tourismStays, data.tourism.stays || []);
    } else if (tourismSection) {
      tourismSection.classList.add('d-none');
    }
  }

  function renderExternalHospitals(disc) {
    if (!extSectionEl || !extCardsEl) return;
    extSectionEl.classList.remove('d-none');
    extCardsEl.innerHTML = '';

    var items = (disc && disc.discoveredHospitals) ? disc.discoveredHospitals : [];
    if (extCountEl) extCountEl.textContent = String(items.length);
    if (extCacheBadgeEl) {
      extCacheBadgeEl.classList.toggle('d-none', !(disc && disc.externalCached));
    }

    if (disc && !disc.externalAvailable) {
      if (extErrorEl) {
        extErrorEl.textContent = disc.externalError || 'External Geoapify discovery is currently unavailable.';
        extErrorEl.classList.remove('d-none');
      }
      return;
    }
    if (extErrorEl) extErrorEl.classList.add('d-none');

    if (!items.length) {
      var emptyCol = el('div', 'col-12');
      emptyCol.appendChild(el('div', 'alert alert-light border small mb-0', 'No external hospital places returned for this search area.'));
      extCardsEl.appendChild(emptyCol);
      return;
    }

    items.forEach(function (d) {
      var col = el('div', 'col-md-6 col-lg-4');
      var card = el('div', 'cj-card cj-card-hover cj-sync-card p-3 h-100 d-flex flex-column justify-content-between');
      var key = 'ext:' + d.placeId;
      card.setAttribute('data-hosp-key', key);
      card.addEventListener('click', function (ev) {
        if (ev.target.tagName !== 'A' && ev.target.tagName !== 'BUTTON') {
          highlightSyncedItem(key, false);
        }
      });

      var top = el('div');
      var badgeRow = el('div', 'd-flex flex-wrap justify-content-between align-items-center gap-1 mb-2');
      badgeRow.appendChild(el('span', 'badge rounded-pill badge-premium', d.externalLabel || 'External Place Data · Not Verified by CareJourney'));
      if (d.distanceKm !== null && d.distanceKm !== undefined) {
        badgeRow.appendChild(el('span', 'small text-muted fw-semibold', d.distanceKm + ' km'));
      }
      top.appendChild(badgeRow);
      top.appendChild(el('h4', 'h6 fw-bold mb-1', d.name));
      if (d.address) top.appendChild(el('div', 'small text-muted mb-1', d.address));
      if (d.phone) top.appendChild(el('div', 'small text-muted', 'Phone: ' + d.phone));

      var actions = el('div', 'd-flex flex-wrap gap-2 pt-2 mt-2 border-top');
      var prefLink = el('a', 'btn btn-outline-navy btn-sm flex-grow-1', 'Select Preference in Quote');
      prefLink.href = '/quote?externalHospital=' + encodeURIComponent(d.name + (d.cityName ? ' (' + d.cityName + ')' : '') + ' [Geoapify: ' + d.placeId + ']');
      actions.appendChild(prefLink);

      if (d.websiteUrl) {
        var site = el('a', 'btn btn-light border btn-sm', 'Website');
        site.href = d.websiteUrl;
        site.target = '_blank';
        site.rel = 'noopener noreferrer';
        actions.appendChild(site);
      }

      card.appendChild(top);
      card.appendChild(actions);
      col.appendChild(card);
      extCardsEl.appendChild(col);
    });
  }

  function renderTourList(container, tours) {
    container.innerHTML = '';
    tours.forEach(function (t) {
      var li = el('li', 'p-2 rounded border bg-light');
      var top = el('div', 'd-flex justify-content-between align-items-start gap-2');
      top.appendChild(el('span', 'fw-semibold small', t.name));
      top.appendChild(el('span', 'small fw-bold text-primary text-nowrap', t.formattedConverted));
      li.appendChild(top);
      if (t.description) li.appendChild(el('div', 'small text-muted mt-1', t.description));
      container.appendChild(li);
    });
  }

  function renderStayList(container, stays) {
    container.innerHTML = '';
    stays.forEach(function (s) {
      var li = el('li', 'p-2 rounded border bg-light');
      var top = el('div', 'd-flex justify-content-between align-items-start gap-2');
      top.appendChild(el('span', 'fw-semibold small', s.name));
      top.appendChild(el('span', 'small fw-bold text-primary text-nowrap', s.formattedConverted + '/night'));
      li.appendChild(top);
      li.appendChild(el('div', 'small text-muted mt-1', s.type + ' · ' + s.distanceKm + ' km · ' + s.formattedInr));
      container.appendChild(li);
    });
  }

  function hideCitySuggestions() {
    if (citySuggestionsEl) {
      citySuggestionsEl.innerHTML = '';
      citySuggestionsEl.classList.add('d-none');
    }
  }

  function selectAutocompleteCity(cityObj) {
    selectedCityContext = cityObj;
    if (citySearchInput) citySearchInput.value = cityObj.name;
    hideCitySuggestions();
    if (citySelect && cityObj.careJourneyCitySlug) {
      citySelect.value = cityObj.careJourneyCitySlug;
    } else if (citySelect) {
      citySelect.value = '';
    }
    runCityDiscovery(cityObj.careJourneyCitySlug || cityObj.name, cityObj);
  }

  function loadPublicCitySuggestions(queryText, autoPickFirst) {
    var trimmed = (queryText || '').trim();
    if (trimmed.length < 2) {
      hideCitySuggestions();
      return;
    }
    fetch('/api/public/cities/autocomplete?q=' + encodeURIComponent(trimmed), { headers: { Accept: 'application/json' } })
      .then(function (r) { return r.ok ? r.json() : []; })
      .then(function (items) {
        if (!Array.isArray(items) || !items.length) {
          hideCitySuggestions();
          if (autoPickFirst) runCityDiscovery(trimmed, null);
          return;
        }
        if (autoPickFirst) {
          selectAutocompleteCity(items[0]);
          return;
        }
        if (!citySuggestionsEl) return;
        citySuggestionsEl.innerHTML = '';
        items.forEach(function (item) {
          var btn = el('button', 'list-group-item list-group-item-action py-2 small text-start', item.displayName || item.name);
          btn.type = 'button';
          btn.addEventListener('click', function () {
            selectAutocompleteCity(item);
          });
          citySuggestionsEl.appendChild(btn);
        });
        citySuggestionsEl.classList.remove('d-none');
      })
      .catch(function () { hideCitySuggestions(); });
  }

  if (mapToggleBtn && mapPanel) {
    mapToggleBtn.addEventListener('click', function () {
      var opening = mapPanel.classList.contains('d-none');
      mapPanel.classList.toggle('d-none', !opening);
      mapToggleBtn.setAttribute('aria-expanded', opening ? 'true' : 'false');
      if (mapToggleLabel) {
        mapToggleLabel.textContent = opening
          ? (root.dataset.msgHideMap || 'Hide Map View')
          : (root.dataset.msgShowMap || 'Show Map View');
      }
      if (opening && finderMap) {
        setTimeout(function () { finderMap.invalidateSize(); }, 50);
      }
    });
  }

  if (listFocusBtn && cardsEl) {
    listFocusBtn.addEventListener('click', function () {
      if (!resultsEl.classList.contains('d-none')) {
        resultsEl.scrollIntoView({ behavior: 'smooth', block: 'start' });
      } else if (extSectionEl && !extSectionEl.classList.contains('d-none')) {
        extSectionEl.scrollIntoView({ behavior: 'smooth', block: 'start' });
      }
    });
  }

  if (citySearchInput) {
    citySearchInput.addEventListener('input', function () {
      clearTimeout(acTimer);
      acTimer = setTimeout(function () {
        loadPublicCitySuggestions(citySearchInput.value, false);
      }, 300);
    });
    citySearchInput.addEventListener('keydown', function (ev) {
      if (ev.key === 'Enter') {
        ev.preventDefault();
        loadPublicCitySuggestions(citySearchInput.value, true);
      }
    });
  }
  if (citySearchBtn) {
    citySearchBtn.addEventListener('click', function () {
      loadPublicCitySuggestions(citySearchInput ? citySearchInput.value : '', true);
    });
  }

  function onDropdownFilterChange() {
    var val = citySelect ? citySelect.value.trim() : '';
    if (val) {
      selectedCityContext = null;
      if (citySearchInput) {
        var opt = citySelect.options[citySelect.selectedIndex];
        citySearchInput.value = opt ? opt.text : val;
      }
      runCityDiscovery(val, null);
    } else {
      showGate();
    }
  }

  citySelect.addEventListener('change', onDropdownFilterChange);
  treatmentSelect.addEventListener('change', function () {
    if (citySelect.value || selectedCityContext) {
      runCityDiscovery(citySelect.value || (selectedCityContext && selectedCityContext.name), selectedCityContext);
    }
  });
  categorySelect.addEventListener('change', function () {
    if (citySelect.value || selectedCityContext) {
      runCityDiscovery(citySelect.value || (selectedCityContext && selectedCityContext.name), selectedCityContext);
    }
  });
  if (hospitalSearchInput) {
    hospitalSearchInput.addEventListener('input', function () {
      clearTimeout(hospSearchTimer);
      hospSearchTimer = setTimeout(function () {
        if (citySelect.value || selectedCityContext) {
          runCityDiscovery(citySelect.value || (selectedCityContext && selectedCityContext.name), selectedCityContext);
        }
      }, 250);
    });
  }

  document.addEventListener('click', function (ev) {
    if (citySuggestionsEl && citySearchInput && !citySuggestionsEl.contains(ev.target) && ev.target !== citySearchInput) {
      hideCitySuggestions();
    }
  });

  initDefaultMap();
  if (citySelect.value) {
    runCityDiscovery(citySelect.value, null);
  } else {
    showGate();
  }
})();
