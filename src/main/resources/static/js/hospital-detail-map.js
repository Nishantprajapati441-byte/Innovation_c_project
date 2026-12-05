// CareJourney India — Public Hospital Map & Geoapify Nearby Accommodation (backend-proxied, no API key in browser)
(function () {
  var root = document.getElementById('hospital-location-section');
  if (!root) return;

  var hasCoords = root.dataset.hasCoords === 'true';
  if (!hasCoords) return;

  var lat = parseFloat(root.dataset.lat);
  var lon = parseFloat(root.dataset.lon);
  if (isNaN(lat) || isNaN(lon)) return;

  var hospitalSlug = root.dataset.slug || '';
  var hospitalName = root.dataset.name || '';
  var hospitalAddress = root.dataset.address || '';
  var staysEnabled = root.dataset.staysEnabled === 'true';

  var mapEl = document.getElementById('hospital-detail-map');
  var radiusSelect = document.getElementById('nearby-stays-radius');
  var refreshBtn = document.getElementById('nearby-stays-refresh');
  var loadingEl = document.getElementById('nearby-stays-loading');
  var errorEl = document.getElementById('nearby-stays-error');
  var emptyEl = document.getElementById('nearby-stays-empty');
  var listEl = document.getElementById('nearby-stays-list');

  var map = null;
  var stayMarkersLayer = null;
  var stayMarkerByIndex = [];

  function el(tag, className, text) {
    var node = document.createElement(tag);
    if (className) node.className = className;
    if (text !== undefined && text !== null) node.textContent = String(text);
    return node;
  }

  function categoryLabel(code) {
    if (code === 'HOTEL') return root.dataset.msgCatHotel || 'Hotel';
    if (code === 'GUEST_HOUSE') return root.dataset.msgCatGuestHouse || 'Guest House';
    if (code === 'SERVICED_APARTMENT') return root.dataset.msgCatApartment || 'Serviced Apartment';
    return root.dataset.msgCatAccommodation || 'Accommodation';
  }

  function buildHospitalPopupNode() {
    var box = el('div');
    box.appendChild(el('strong', 'd-block mb-1', hospitalName));
    if (hospitalAddress) {
      box.appendChild(el('div', 'small text-muted', hospitalAddress));
    }
    return box;
  }

  function buildStayPopupNode(stay) {
    var box = el('div');
    box.appendChild(el('strong', 'd-block', stay.name));
    box.appendChild(el('div', 'small text-primary fw-semibold', categoryLabel(stay.categoryCode) + ' · ' + stay.distanceKm + ' km'));
    if (stay.address) {
      box.appendChild(el('div', 'small text-muted mt-1', stay.address));
    }
    if (stay.websiteUrl) {
      var link = el('a', 'small d-inline-block mt-1', root.dataset.msgWebsite || 'Official Website');
      link.href = stay.websiteUrl;
      link.target = '_blank';
      link.rel = 'noopener noreferrer';
      box.appendChild(link);
    }
    return box;
  }

  function initMap() {
    if (!mapEl) return;
    if (typeof window.L === 'undefined') {
      mapEl.innerHTML = '';
      mapEl.appendChild(el('div', 'p-3 small text-muted', 'Map preview unavailable offline. Coordinates: ' + lat + ', ' + lon));
      return;
    }

    map = window.L.map(mapEl, { zoomControl: true }).setView([lat, lon], 15);
    window.L.tileLayer('https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png', {
      maxZoom: 19,
      attribution: '&copy; OpenStreetMap contributors'
    }).addTo(map);

    var hospitalMarker = window.L.marker([lat, lon]).addTo(map);
    hospitalMarker.bindPopup(buildHospitalPopupNode()).openPopup();
    stayMarkersLayer = window.L.layerGroup().addTo(map);
  }

  function renderNearbyStays(stays) {
    if (!listEl) return;
    listEl.innerHTML = '';
    stayMarkerByIndex = [];
    if (stayMarkersLayer) {
      stayMarkersLayer.clearLayers();
    }

    if (!stays || !stays.length) {
      if (emptyEl) emptyEl.classList.remove('d-none');
      if (map) map.setView([lat, lon], 15);
      return;
    }

    if (emptyEl) emptyEl.classList.add('d-none');
    var boundsPoints = [[lat, lon]];

    stays.forEach(function (stay, idx) {
      var col = el('div', 'col-md-6');
      var card = el('div', 'p-3 rounded border bg-light h-100 d-flex flex-column justify-content-between gap-2');

      var top = el('div');
      var headerRow = el('div', 'd-flex justify-content-between align-items-start gap-2 mb-1');
      headerRow.appendChild(el('div', 'fw-bold small', stay.name));
      headerRow.appendChild(el('span', 'badge bg-primary text-nowrap', stay.distanceKm + ' km'));
      top.appendChild(headerRow);

      top.appendChild(el('span', 'badge badge-value mb-2', categoryLabel(stay.categoryCode)));

      var addrText = stay.address || (root.dataset.msgAddressMissing || 'Address not provided by provider');
      top.appendChild(el('div', 'small text-muted mb-1', addrText));
      top.appendChild(el('div', 'small text-muted', stay.latitude + ', ' + stay.longitude));
      card.appendChild(top);

      var actions = el('div', 'd-flex flex-wrap align-items-center justify-content-between gap-2 pt-2 border-top');
      if (stay.websiteUrl) {
        var siteLink = el('a', 'btn btn-outline-navy btn-sm', root.dataset.msgWebsite || 'Official Website');
        siteLink.href = stay.websiteUrl;
        siteLink.target = '_blank';
        siteLink.rel = 'noopener noreferrer';
        actions.appendChild(siteLink);
      } else {
        actions.appendChild(el('span', 'small text-muted', root.dataset.msgNoWebsite || 'Website not listed'));
      }

      if (map && stay.latitude !== null && stay.longitude !== null) {
        var sLat = parseFloat(stay.latitude);
        var sLon = parseFloat(stay.longitude);
        if (!isNaN(sLat) && !isNaN(sLon)) {
          boundsPoints.push([sLat, sLon]);
          var stayMarker = window.L.circleMarker([sLat, sLon], {
            radius: 8,
            color: '#1b365d',
            weight: 2,
            fillColor: '#c59b27',
            fillOpacity: 0.9
          }).addTo(stayMarkersLayer);
          stayMarker.bindPopup(buildStayPopupNode(stay));
          stayMarkerByIndex[idx] = stayMarker;

          var focusBtn = el('button', 'btn btn-sm btn-link text-decoration-none p-0', root.dataset.msgShowOnMap || 'Show on map');
          focusBtn.type = 'button';
          focusBtn.addEventListener('click', function () {
            map.setView([sLat, sLon], 16);
            stayMarker.openPopup();
          });
          actions.appendChild(focusBtn);
        }
      }

      card.appendChild(actions);
      col.appendChild(card);
      listEl.appendChild(col);
    });

    if (map && typeof window.L !== 'undefined' && boundsPoints.length > 1) {
      map.fitBounds(window.L.latLngBounds(boundsPoints), { padding: [30, 30], maxZoom: 15 });
    }
  }

  function loadNearbyStays() {
    if (!staysEnabled || !hospitalSlug || !listEl) return;

    var radiusKm = radiusSelect ? radiusSelect.value : (root.dataset.defaultRadius || '5');
    if (loadingEl) loadingEl.classList.remove('d-none');
    if (errorEl) errorEl.classList.add('d-none');
    if (emptyEl) emptyEl.classList.add('d-none');

    fetch('/api/hospitals/' + encodeURIComponent(hospitalSlug) + '/nearby-stays?radiusKm=' + encodeURIComponent(radiusKm), {
      headers: { 'Accept': 'application/json' }
    })
      .then(function (resp) {
        if (!resp.ok) throw new Error('HTTP ' + resp.status);
        return resp.json();
      })
      .then(function (data) {
        if (!data || !data.available) {
          if (listEl) listEl.innerHTML = '';
          if (stayMarkersLayer) stayMarkersLayer.clearLayers();
          if (errorEl) {
            errorEl.textContent = (data && data.message) ? data.message : (root.dataset.msgUnavailable || 'Nearby accommodation search is currently unavailable.');
            errorEl.classList.remove('d-none');
          }
          return;
        }
        renderNearbyStays(data.stays || []);
      })
      .catch(function () {
        if (listEl) listEl.innerHTML = '';
        if (errorEl) {
          errorEl.textContent = root.dataset.msgUnavailable || 'Unable to load nearby accommodation right now.';
          errorEl.classList.remove('d-none');
        }
      })
      .finally(function () {
        if (loadingEl) loadingEl.classList.add('d-none');
      });
  }

  initMap();
  if (staysEnabled) {
    if (radiusSelect) radiusSelect.addEventListener('change', loadNearbyStays);
    if (refreshBtn) refreshBtn.addEventListener('click', loadNearbyStays);
    loadNearbyStays();
  }
})();
