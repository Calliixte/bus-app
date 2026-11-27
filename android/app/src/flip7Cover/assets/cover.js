/* Proposition A : déplace le refresh dans le dock et conserve le reste du JS partagé. */
(function () {
  const $ = selector => document.querySelector(selector);

  function openCoverSettings() {
    if (!cfg.hasKey) {
      $('#dKey').showModal();
      return;
    }
    $('#dSettings').showModal();
  }

  function restoreStandardSettingsAction() {
    const cards = $('#tlCards');
    if (!cards) return;
    cards.onclick = () => {
      if (!cfg.hasKey) {
        $('#dKey').showModal();
        return;
      }
      userToggledMode = true;
      document.body.classList.remove('timeline-mode');
    };
  }

  function ensureCoverChrome() {
    const timeline = $('#timelineView');
    const top = timeline?.querySelector('.pa-top');
    const tabs = $('#tlTabs');
    const refresh = $('#tlRefresh');
    if (!timeline || !top || !tabs || !refresh) return false;

    if (!top.querySelector('.cover-heading')) {
      const heading = document.createElement('div');
      heading.className = 'cover-heading';
      heading.appendChild(tabs);
      const subtitle = document.createElement('div');
      subtitle.className = 'cover-subtitle';
      subtitle.textContent = 'Temps réel · 2 prochaines heures';
      heading.appendChild(subtitle);
      top.insertBefore(heading, top.firstChild);
    }

    if (!$('#coverDock')) {
      const dock = document.createElement('div');
      dock.id = 'coverDock';
      refresh.classList.add('cover-refresh');
      refresh.setAttribute('aria-label', 'Actualiser les horaires');
      refresh.innerHTML = '<span class="cover-refresh-icon" aria-hidden="true">↻</span><span>Actualiser</span>';
      dock.appendChild(refresh);
      timeline.appendChild(dock);
    }

    if (!$('#coverCameraSpace')) {
      const cameraSpace = document.createElement('div');
      cameraSpace.id = 'coverCameraSpace';
      cameraSpace.setAttribute('aria-hidden', 'true');
      timeline.appendChild(cameraSpace);
    }

    const cards = $('#tlCards');
    if (cards) {
      cards.setAttribute('aria-label', 'Ouvrir les réglages');
      cards.onclick = openCoverSettings;
    }

    const count = $('#tlCountBtn');
    if (count) {
      count.setAttribute('aria-label', 'Choisir un arrêt');
      count.title = 'Choisir un arrêt';
    }
    return true;
  }

  function removeCoverChrome() {
    const top = $('#timelineView .pa-top');
    const tabs = $('#tlTabs');
    const refresh = $('#tlRefresh');
    if (top && tabs) {
      top.insertBefore(tabs, $('#tlCountBtn'));
      top.querySelector('.cover-heading')?.remove();
    }
    if (top && refresh) {
      refresh.classList.remove('cover-refresh');
      refresh.textContent = '↻';
      refresh.setAttribute('aria-label', 'Rafraîchir');
      top.insertBefore(refresh, $('#tlCards'));
    }
    const count = $('#tlCountBtn');
    if (count) {
      count.removeAttribute('aria-label');
      count.title = 'Liste complète des arrêts';
    }
    $('#coverDock')?.remove();
    $('#coverCameraSpace')?.remove();
    restoreStandardSettingsAction();
  }

  window.__onCoverGeometry = function (geometry) {
    if (!geometry || !geometry.enabled) {
      document.body.classList.remove('cover-active');
      removeCoverChrome();
      return;
    }
    if (!ensureCoverChrome()) return;

    const root = document.documentElement;
    root.style.setProperty('--cover-dock-width', geometry.dockWidth + 'px');
    root.style.setProperty('--cover-camera-width', geometry.cameraWidth + 'px');
    root.style.setProperty('--cover-camera-height', geometry.cameraHeight + 'px');
    root.style.setProperty('--cover-main-bottom', geometry.mainContentBottom + 'px');
    document.body.classList.add('timeline-mode', 'cover-active');
  };

  if (window.AndroidBridge && window.AndroidBridge.coverGeometry) {
    try {
      window.__onCoverGeometry(JSON.parse(window.AndroidBridge.coverGeometry()));
    } catch (_) {
      // Le layout standard reste utilisable si la géométrie native échoue.
    }
  }
})();
