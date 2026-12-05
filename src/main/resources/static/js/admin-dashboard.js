// CareJourney India — Admin Dashboard Chart.js rendering + SSE live request badge + 10s polling fallback
(function () {
  var data = window.CJ_DASHBOARD_DATA || {};

  function renderChart(canvasId, type, rows, label, colors) {
    var el = document.getElementById(canvasId);
    if (!el || typeof Chart === 'undefined') return;
    var labels = (rows || []).map(function (r) { return r.label; });
    var counts = (rows || []).map(function (r) { return r.count; });

    if (!labels.length) {
      labels = ['No data yet'];
      counts = [0];
    }

    new Chart(el.getContext('2d'), {
      type: type,
      data: {
        labels: labels,
        datasets: [{
          label: label,
          data: counts,
          backgroundColor: colors,
          borderColor: '#2563EB',
          tension: 0.25
        }]
      },
      options: {
        responsive: true,
        plugins: { legend: { display: type === 'doughnut' } }
      }
    });
  }

  renderChart('chart-regions', 'doughnut', data.visitorsByRegion, 'Visits', ['#2563EB', '#172554', '#C5A46D', '#E0F2FE', '#1E40AF']);
  renderChart('chart-treatments', 'bar', data.requestsByTreatment, 'Requests', '#2563EB');
  renderChart('chart-countries', 'bar', data.requestsByCountry, 'Requests by Country', '#172554');
  renderChart('chart-timeline', 'line', data.requestsOverTime, 'Requests', 'rgba(37, 99, 235, 0.25)');

  var lastKnownCount = parseInt((document.getElementById('live-request-badge') || {}).textContent || '0', 10) || 0;

  function showToast(text) {
    var toast = document.getElementById('live-request-toast');
    var toastText = document.getElementById('live-toast-text');
    if (toast && toastText) {
      toastText.textContent = text;
      toast.classList.remove('d-none');
    }
  }

  function prependRequestRow(payload) {
    var tbody = document.getElementById('latest-requests-body');
    if (!tbody) return;
    var tr = document.createElement('tr');
    var tdName = document.createElement('td');
    tdName.className = 'fw-semibold';
    tdName.textContent = payload.name;
    var tdCountry = document.createElement('td');
    tdCountry.textContent = payload.country;
    var tdTreat = document.createElement('td');
    tdTreat.textContent = payload.treatmentName;
    var tdStatus = document.createElement('td');
    var span = document.createElement('span');
    span.className = 'badge badge-premium';
    span.textContent = payload.status || 'NEW';
    tdStatus.appendChild(span);
    var tdLink = document.createElement('td');
    var a = document.createElement('a');
    a.className = 'btn btn-outline-navy btn-sm';
    a.href = '/admin/patients/' + payload.id;
    a.textContent = 'Open';
    tdLink.appendChild(a);
    tr.append(tdName, tdCountry, tdTreat, tdStatus, tdLink);
    tbody.prepend(tr);
  }

  // Primary live channel: Server-Sent Events (SseEmitter)
  if (typeof EventSource !== 'undefined') {
    var sse = new EventSource('/admin/events/requests');
    sse.addEventListener('patient-request', function (ev) {
      try {
        var payload = JSON.parse(ev.data);
        lastKnownCount += 1;
        var badge = document.getElementById('live-request-badge');
        if (badge) badge.textContent = String(lastKnownCount);
        showToast(payload.name + ' (' + payload.country + ') — ' + payload.treatmentName);
        prependRequestRow(payload);
      } catch (e) {
        // Ignore malformed SSE payload
      }
    });
  }

  // Fallback: 10-second polling check so live badge updates even behind buffering proxies
  setInterval(function () {
    fetch('/admin/api/latest-requests', { headers: { Accept: 'application/json' } })
      .then(function (r) { return r.ok ? r.json() : null; })
      .then(function (res) {
        if (!res) return;
        var badge = document.getElementById('live-request-badge');
        if (typeof res.newCount === 'number' && res.newCount > lastKnownCount) {
          lastKnownCount = res.newCount;
          if (badge) badge.textContent = String(res.newCount);
          if (Array.isArray(res.requests) && res.requests.length) {
            var latest = res.requests[0];
            showToast(latest.name + ' (' + latest.country + ') — ' + latest.treatmentName);
          }
        }
      })
      .catch(function () {});
  }, 10000);
})();
