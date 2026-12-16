(function () {
  'use strict';

  var ACCENTS = ['#7dd3fc', '#a78bfa', '#34d399', '#fbbf24', '#fb7185', '#60a5fa'];
  var ACCENT_KEY = 'escapes-accent';

  var state = {
    catalog: null,
    loading: true,
    error: '',
    downloads: {},
    selected: '',
    busy: {},
    rowErrors: {},
    filter: 'all'
  };

  var els = {};

  function bridge() {
    return window.Escapes || null;
  }

  function $(id) {
    return document.getElementById(id);
  }

  function clamp(value) {
    return Math.max(0, Math.min(255, Math.round(value)));
  }

  function hexToRgb(hex) {
    return [
      parseInt(hex.slice(1, 3), 16),
      parseInt(hex.slice(3, 5), 16),
      parseInt(hex.slice(5, 7), 16)
    ];
  }

  function rgbToHex(rgb) {
    return '#' + rgb.map(function (value) {
      var part = clamp(value).toString(16);
      return part.length === 1 ? '0' + part : part;
    }).join('');
  }

  function mixWithBlack(rgb, amount) {
    return rgb.map(function (value) {
      return value * (1 - amount);
    });
  }

  function applyAccent(hex) {
    var rgb = hexToRgb(hex);
    var root = document.documentElement.style;
    root.setProperty('--accent', hex);
    root.setProperty('--accent-rgb', rgb.join(', '));
    root.setProperty('--accent-secondary', rgbToHex(mixWithBlack(rgb, 0.45)));
    root.setProperty('--accent-soft', 'rgba(' + rgb.join(', ') + ', 0.14)');
    root.setProperty('--accent-line', 'rgba(' + rgb.join(', ') + ', 0.35)');
  }

  function buildAccentPicker() {
    var saved = '';
    try {
      saved = localStorage.getItem(ACCENT_KEY) || '';
    } catch (error) {
      saved = '';
    }
    if (ACCENTS.indexOf(saved) === -1) {
      saved = ACCENTS[0];
    }
    applyAccent(saved);

    els.accentPicker.textContent = '';
    ACCENTS.forEach(function (hex) {
      var button = document.createElement('button');
      button.type = 'button';
      button.className = 'accent-swatch' + (hex === saved ? ' selected' : '');
      button.style.background = hex;
      button.setAttribute('aria-label', 'Accent colour ' + hex);
      button.addEventListener('click', function () {
        applyAccent(hex);
        try {
          localStorage.setItem(ACCENT_KEY, hex);
        } catch (error) {
          // Private mode or storage full: the colour still changes for this visit.
        }
        Array.prototype.forEach.call(els.accentPicker.children, function (child) {
          child.classList.toggle('selected', child === button);
        });
      });
      els.accentPicker.appendChild(button);
    });
  }

  function formatBytes(bytes) {
    var size = Number(bytes) || 0;
    if (size >= 1024 * 1024) {
      return (size / (1024 * 1024)).toFixed(1) + ' MB';
    }
    if (size >= 1024) {
      return Math.round(size / 1024) + ' KB';
    }
    return size + ' B';
  }

  function refreshState() {
    var api = bridge();
    if (!api) {
      return;
    }
    try {
      var parsed = JSON.parse(api.getState() || '{}');
      var downloads = {};
      (parsed.downloaded || []).forEach(function (item) {
        if (item && item.id) {
          downloads[item.id] = item;
        }
      });
      state.downloads = downloads;
      state.selected = parsed.selected || '';
    } catch (error) {
      // Keep the previous state when the bridge returns something unexpected.
    }
  }

  function applyCatalog(data) {
    if (!data || !Array.isArray(data.wallpapers)) {
      return false;
    }
    state.catalog = data.wallpapers.filter(function (item) {
      return item && typeof item.id === 'string' && typeof item.title === 'string' &&
        (item.kind === 'html' || item.kind === 'video') && typeof item.url === 'string';
    });
    return true;
  }

  function setCatalogFromJson(json) {
    if (!json) {
      return false;
    }
    try {
      return applyCatalog(JSON.parse(json));
    } catch (error) {
      return false;
    }
  }

  function renderStatus() {
    var total = state.catalog ? state.catalog.length : 0;
    var downloaded = Object.keys(state.downloads).length;
    els.status.classList.toggle('error', Boolean(state.error) && !state.catalog);
    if (state.loading && !state.catalog) {
      els.status.textContent = 'Loading the wallpaper library...';
      return;
    }
    if (!state.catalog) {
      els.status.textContent = state.error || 'No wallpapers loaded yet. Tap the refresh button.';
      return;
    }
    var text = total + ' wallpapers \u00b7 ' + downloaded + ' downloaded on this phone';
    if (state.error) {
      text += ' \u00b7 saved copy shown (' + state.error + ')';
    }
    els.status.textContent = text;
  }

  function renderLibrary() {
    els.library.textContent = '';
    if (!state.catalog) {
      if (!state.loading) {
        var empty = document.createElement('div');
        empty.className = 'empty';
        empty.textContent = state.error || 'The library is empty.';
        els.library.appendChild(empty);
      }
      return;
    }

    var items = state.catalog.filter(function (item) {
      if (state.filter === 'html' || state.filter === 'video') {
        return item.kind === state.filter;
      }
      if (state.filter === 'downloaded') {
        return Boolean(state.downloads[item.id]);
      }
      return true;
    });

    if (items.length === 0) {
      var none = document.createElement('div');
      none.className = 'empty';
      none.textContent = state.filter === 'downloaded'
        ? 'No wallpapers downloaded yet. Tap Download on any wallpaper to keep it on this phone.'
        : 'No wallpapers in this group.';
      els.library.appendChild(none);
      return;
    }

    var api = bridge();
    items.forEach(function (item) {
      var downloaded = state.downloads[item.id];
      var card = document.createElement('article');
      card.className = 'card' + (state.selected === item.id ? ' current' : '');

      var head = document.createElement('div');
      head.className = 'card-head';

      var main = document.createElement('div');
      var title = document.createElement('h2');
      title.className = 'card-title';
      title.textContent = item.title;
      var meta = document.createElement('div');
      meta.className = 'card-meta';
      meta.textContent = (item.kind === 'video' ? 'Video' : 'HTML scene') +
        ' \u00b7 ' + formatBytes(item.bytes);
      main.appendChild(title);
      main.appendChild(meta);

      var pills = document.createElement('div');
      pills.className = 'card-pills';
      if (state.selected === item.id) {
        var currentPill = document.createElement('span');
        currentPill.className = 'pill';
        currentPill.textContent = 'Current';
        pills.appendChild(currentPill);
      }
      var kindPill = document.createElement('span');
      kindPill.className = 'pill' + (item.kind === 'video' ? ' video' : '');
      kindPill.textContent = item.kind === 'video' ? 'MP4' : 'HTML';
      pills.appendChild(kindPill);

      head.appendChild(main);
      head.appendChild(pills);
      card.appendChild(head);

      var actions = document.createElement('div');
      actions.className = 'card-actions';

      if (downloaded) {
        var applyButton = document.createElement('button');
        applyButton.type = 'button';
        applyButton.className = 'btn primary';
        applyButton.textContent = state.selected === item.id ? 'Apply again' : 'Apply';
        applyButton.disabled = !api;
        applyButton.addEventListener('click', function () {
          if (!api) {
            return;
          }
          var opened = api.applyWallpaper(item.id);
          if (opened) {
            state.selected = item.id;
            state.rowErrors[item.id] = '';
          } else {
            state.rowErrors[item.id] = 'Download the wallpaper first.';
          }
          refreshState();
          render();
        });
        actions.appendChild(applyButton);

        var removeButton = document.createElement('button');
        removeButton.type = 'button';
        removeButton.className = 'btn ghost';
        removeButton.textContent = 'Remove';
        removeButton.disabled = !api || Boolean(state.busy[item.id]);
        removeButton.addEventListener('click', function () {
          if (!api) {
            return;
          }
          api.deleteDownload(item.id);
          refreshState();
          render();
        });
        actions.appendChild(removeButton);
      } else {
        var downloadButton = document.createElement('button');
        downloadButton.type = 'button';
        downloadButton.className = 'btn primary';
        var busy = Boolean(state.busy[item.id]);
        downloadButton.textContent = busy ? 'Downloading...' : 'Download';
        downloadButton.disabled = !api || busy;
        downloadButton.addEventListener('click', function () {
          if (!api || state.busy[item.id]) {
            return;
          }
          state.busy[item.id] = true;
          state.rowErrors[item.id] = '';
          render();
          api.download(item.id, item.kind, item.url);
        });
        actions.appendChild(downloadButton);
      }

      card.appendChild(actions);

      if (state.rowErrors[item.id]) {
        var errorLine = document.createElement('div');
        errorLine.className = 'card-error';
        errorLine.textContent = state.rowErrors[item.id];
        card.appendChild(errorLine);
      }

      els.library.appendChild(card);
    });
  }

  function render() {
    renderStatus();
    renderLibrary();
  }

  function bind() {
    els.refreshButton.addEventListener('click', function () {
      var api = bridge();
      if (!api) {
        return;
      }
      state.loading = true;
      state.error = '';
      renderStatus();
      api.refreshCatalog();
    });

    Array.prototype.forEach.call(els.filters.querySelectorAll('.chip'), function (chip) {
      chip.addEventListener('click', function () {
        state.filter = chip.getAttribute('data-filter') || 'all';
        Array.prototype.forEach.call(els.filters.querySelectorAll('.chip'), function (other) {
          other.classList.toggle('selected', other === chip);
        });
        renderLibrary();
      });
    });
  }

  window.escapesApp = {
    onCatalog: function (json, error) {
      state.loading = false;
      state.error = error || '';
      var parsed = setCatalogFromJson(json);
      if (!parsed && error) {
        state.error = error;
      }
      if (parsed && error) {
        state.error = error;
      }
      render();
    },
    onDownload: function (id, ok, message) {
      delete state.busy[id];
      if (!ok) {
        state.rowErrors[id] = message || 'Download failed.';
      }
      refreshState();
      render();
    },
    onResume: function () {
      refreshState();
      render();
    }
  };

  function init() {
    els.accentPicker = $('accentPicker');
    els.refreshButton = $('refreshButton');
    els.filters = $('filters');
    els.status = $('status');
    els.library = $('library');

    buildAccentPicker();
    bind();

    var api = bridge();
    refreshState();
    if (api) {
      var cached = '';
      try {
        cached = api.getCachedCatalog();
      } catch (error) {
        cached = '';
      }
      if (cached && setCatalogFromJson(cached)) {
        state.loading = false;
      }
      render();
      try {
        api.refreshCatalog();
      } catch (error) {
        state.loading = false;
        state.error = 'Could not load the wallpaper library.';
        render();
      }
    } else {
      state.loading = false;
      state.error = 'Open this app on Android to load and apply wallpapers.';
      render();
    }
  }

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', init);
  } else {
    init();
  }
})();
