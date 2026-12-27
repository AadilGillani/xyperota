// Website-only manual placement. No third-party request or storage in the preview.
// Set these public values only after ownership, approval, privacy and CMP review.
(() => {
  'use strict';
  const publisher = '', slot = '';
  const approved = false;
  if (!approved || location.origin !== 'https://xyperota.app' || location.pathname !== '/system-apps.html'
    || !/^ca-pub-[0-9]{16}$/.test(publisher) || !/^[0-9]{10}$/.test(slot)) return;
  const area = document.getElementById('guide-ad');
  if (!area) return;
  // Fail closed until a reviewed consent integration is installed.
  document.addEventListener('xyperota:guide-ads-consented', () => {
    if (!area.hidden || area.querySelector('ins')) return;
    const unit = document.createElement('ins');
    unit.className = 'adsbygoogle';
    unit.style.display = 'block';
    unit.dataset.adClient = publisher;
    unit.dataset.adSlot = slot;
    unit.dataset.adFormat = 'auto';
    unit.dataset.fullWidthResponsive = 'true';
    area.append(unit);
    area.hidden = false;
    const loader = document.createElement('script');
    loader.async = true;
    loader.crossOrigin = 'anonymous';
    loader.src = 'https://pagead2.googlesyndication.com/pagead/js/adsbygoogle.js?client=' + publisher;
    loader.onerror = () => { area.hidden = true; };
    document.head.append(loader);
    (window.adsbygoogle = window.adsbygoogle || []).push({});
  }, {once:true});
})();
