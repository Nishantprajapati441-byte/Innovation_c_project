// CareJourney India — Vanilla JavaScript helpers
(function () {
  document.addEventListener('DOMContentLoaded', function () {
    var notice = document.getElementById('cj-cookie-notice');
    var acceptBtn = document.getElementById('cj-cookie-accept');

    if (notice && acceptBtn) {
      if (!localStorage.getItem('cj_cookie_accepted')) {
        notice.classList.remove('d-none');
      }
      acceptBtn.addEventListener('click', function () {
        localStorage.setItem('cj_cookie_accepted', '1');
        notice.classList.add('d-none');
      });
    }
    var header = document.querySelector('.cj-site-header');
    if (header) {
      var updateHeaderShadow = function () {
        header.classList.toggle('is-scrolled', window.scrollY > 12);
      };
      updateHeaderShadow();
      window.addEventListener('scroll', updateHeaderShadow, { passive: true });
    }
  });
})();
