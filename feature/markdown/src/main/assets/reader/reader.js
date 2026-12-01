/* MarkForge reader: renders normalized Markdown with offline MathJax, highlight.js and Mermaid.
 * Math has already been extracted by Kotlin (MathNormalizer) and replaced with
 * \uE000<index>\uE001 placeholders, so Markdown parsing can never mangle it. */
(function () {
  'use strict';
  var OPEN = '\uE000', CLOSE = '\uE001';
  var PLACEHOLDER = /\uE000(\d+)\uE001/g;
  var TOP_LEVEL_ENVS = /^\\begin\{(equation|align|gather|multline|eqnarray|alignat|flalign)\*?\}/;
  var CALLOUT = /^\s*\[!(NOTE|TIP|IMPORTANT|WARNING|CAUTION)\]\s*/i;
  var CALLOUT_TITLES = { note: 'Note', tip: 'Tip', important: 'Important', warning: 'Warning', caution: 'Caution' };
  var HLJS_LANG_ALIASES = { 'c++': 'cpp', 'sh': 'bash', 'shell': 'bash', 'zsh': 'bash', 'py': 'python', 'js': 'javascript', 'ts': 'typescript', 'kt': 'kotlin', 'yml': 'yaml', 'tex': 'latex', 'md': 'markdown' };

  var bridge = window.MarkForge || null;
  var md = null;
  var mathjaxReady = null, mermaidReady = null;
  var renderToken = 0;

  var mdBreaks = null;
  function parser(breaks) {
    if (md && mdBreaks === !!breaks) return md;
    mdBreaks = !!breaks;
    // breaks: keep single line breaks (copied LLM answers often have no blank lines between blocks).
    md = window.markdownit({ html: true, linkify: true, typographer: false, breaks: mdBreaks });
    if (window.markdownitFootnote) md.use(window.markdownitFootnote);
    md.validateLink = function (url) {
      var u = String(url).trim().toLowerCase();
      return !/^(javascript|vbscript|file):/.test(u) && !(u.indexOf('data:') === 0 && u.indexOf('data:image/') !== 0);
    };
    return md;
  }

  function loadScript(src) {
    return new Promise(function (resolve, reject) {
      var s = document.createElement('script');
      s.src = src; s.onload = resolve; s.onerror = function () { reject(new Error('Could not load ' + src)); };
      document.head.appendChild(s);
    });
  }

  function ensureMathJax() {
    if (!mathjaxReady) {
      window.MathJax = {
        tex: {
          inlineMath: [['\\(', '\\)']], displayMath: [['\\[', '\\]']],
          processEscapes: false, processEnvironments: true, tags: 'ams',
          macros: { R: '\\mathbb{R}', N: '\\mathbb{N}', Z: '\\mathbb{Z}', Q: '\\mathbb{Q}', C: '\\mathbb{C}' }
        },
        svg: { fontCache: 'global' },
        options: { ignoreHtmlClass: 'mf-ignore', processHtmlClass: 'math' },
        startup: { typeset: false }
      };
      mathjaxReady = loadScript('mathjax/tex-svg-full.js').then(function () { return window.MathJax.startup.promise; });
    }
    return mathjaxReady;
  }

  function ensureMermaid(dark) {
    if (!mermaidReady) mermaidReady = loadScript('lib/mermaid.min.js');
    return mermaidReady.then(function () {
      window.mermaid.initialize({ startOnLoad: false, securityLevel: 'strict', theme: dark ? 'dark' : 'default' });
      return window.mermaid;
    });
  }

  /* ---------- sanitizing (raw HTML is allowed in Markdown, scripts are not) ---------- */
  var BLOCKED_TAGS = ['script', 'iframe', 'object', 'embed', 'link', 'meta', 'style', 'base', 'form', 'frame', 'frameset', 'applet'];
  function sanitize(root) {
    BLOCKED_TAGS.forEach(function (t) {
      Array.prototype.slice.call(root.querySelectorAll(t)).forEach(function (n) { n.remove(); });
    });
    Array.prototype.slice.call(root.querySelectorAll('*')).forEach(function (el) {
      Array.prototype.slice.call(el.attributes).forEach(function (a) {
        var name = a.name.toLowerCase(), v = String(a.value).trim().toLowerCase();
        if (name.indexOf('on') === 0) el.removeAttribute(a.name);
        else if ((name === 'href' || name === 'src' || name === 'xlink:href' || name === 'action' || name === 'formaction') &&
                 (/^(javascript|vbscript|file):/.test(v) || (v.indexOf('data:') === 0 && v.indexOf('data:image/') !== 0))) el.removeAttribute(a.name);
      });
      if (el.tagName === 'INPUT' && el.type !== 'checkbox') el.remove();
    });
  }

  /* ---------- post-processing ---------- */
  function texFor(item) {
    var tex = item.t;
    if (item.d) {
      var trimmed = tex.trim();
      return TOP_LEVEL_ENVS.test(trimmed) ? trimmed : '\\[' + tex + '\\]';
    }
    return '\\(' + tex + '\\)';
  }

  function plainWithMath(text, math) {
    return text.replace(PLACEHOLDER, function (_, i) { var m = math[+i]; return m ? m.t.trim() : ''; });
  }

  function insertMath(root, math) {
    var walker = document.createTreeWalker(root, NodeFilter.SHOW_TEXT, null);
    var nodes = [], n;
    while ((n = walker.nextNode())) {
      if (n.nodeValue.indexOf(OPEN) !== -1) nodes.push(n);
    }
    var count = 0;
    nodes.forEach(function (node) {
      var parent = node.parentNode;
      if (!parent || parent.closest && parent.closest('pre, code')) return;
      var text = node.nodeValue, frag = document.createDocumentFragment(), last = 0, m;
      PLACEHOLDER.lastIndex = 0;
      while ((m = PLACEHOLDER.exec(text))) {
        if (m.index > last) frag.appendChild(document.createTextNode(text.slice(last, m.index)));
        var item = math[+m[1]];
        if (item) {
          var span = document.createElement('span');
          span.className = 'math pending' + (item.d ? ' display' : '');
          span.textContent = texFor(item);
          frag.appendChild(span);
          count++;
        }
        last = PLACEHOLDER.lastIndex;
      }
      if (last < text.length) frag.appendChild(document.createTextNode(text.slice(last)));
      parent.replaceChild(frag, node);
    });
    return count;
  }

  function wrapTables(root) {
    Array.prototype.slice.call(root.querySelectorAll('table')).forEach(function (t) {
      if (t.parentNode.classList && t.parentNode.classList.contains('table-wrap')) return;
      var w = document.createElement('div'); w.className = 'table-wrap';
      t.parentNode.insertBefore(w, t); w.appendChild(t);
    });
  }

  function firstTextNode(el) {
    var walker = document.createTreeWalker(el, NodeFilter.SHOW_TEXT, null), n;
    while ((n = walker.nextNode())) { if (n.nodeValue.trim() !== '') return n; }
    return null;
  }

  function taskLists(root) {
    Array.prototype.slice.call(root.querySelectorAll('li')).forEach(function (li) {
      var t = firstTextNode(li);
      if (!t) return;
      var owner = t.parentNode;
      if (owner !== li && !(owner.tagName === 'P' && owner.parentNode === li)) return;
      var m = /^\s*\[([ xX])\]\s+/.exec(t.nodeValue);
      if (!m) return;
      t.nodeValue = t.nodeValue.slice(m[0].length);
      var box = document.createElement('input');
      box.type = 'checkbox'; box.disabled = true; box.checked = m[1] !== ' ';
      owner.insertBefore(box, owner.firstChild);
      li.classList.add('task');
    });
  }

  function callouts(root) {
    Array.prototype.slice.call(root.querySelectorAll('blockquote')).forEach(function (bq) {
      var p = bq.firstElementChild;
      if (!p || p.tagName !== 'P') return;
      var t = firstTextNode(p);
      if (!t || t.parentNode !== p) return;
      var m = CALLOUT.exec(t.nodeValue);
      if (!m) return;
      var kind = m[1].toLowerCase();
      t.nodeValue = t.nodeValue.slice(m[0].length);
      if (p.firstChild && p.firstChild.nodeName === 'BR') p.removeChild(p.firstChild);
      if (!p.textContent.trim() && !p.querySelector('img, .math')) p.remove();
      var title = document.createElement('div');
      title.className = 'callout-title';
      title.textContent = CALLOUT_TITLES[kind];
      bq.insertBefore(title, bq.firstChild);
      bq.classList.add('callout', 'callout-' + kind);
    });
  }

  function copyText(text, button) {
    var ok = false;
    try { if (bridge && bridge.copyCode) { bridge.copyCode(text); ok = true; } } catch (e) { /* fall through */ }
    if (!ok && navigator.clipboard) navigator.clipboard.writeText(text);
    if (button) {
      button.textContent = 'Copied'; button.classList.add('done');
      setTimeout(function () { button.textContent = 'Copy'; button.classList.remove('done'); }, 1500);
    }
  }

  function codeBlocks(root) {
    var mermaidNodes = [];
    Array.prototype.slice.call(root.querySelectorAll('pre > code')).forEach(function (code) {
      var pre = code.parentNode;
      var cls = /language-([\w+#.-]+)/.exec(code.className || '');
      var lang = cls ? cls[1].toLowerCase() : '';
      var source = code.textContent.replace(/\n$/, '');
      if (lang === 'mermaid') {
        var div = document.createElement('div');
        div.className = 'mermaid';
        div.textContent = source;
        div.setAttribute('data-source', source);
        pre.parentNode.replaceChild(div, pre);
        mermaidNodes.push(div);
        return;
      }
      var hl = HLJS_LANG_ALIASES[lang] || lang;
      if (window.hljs) {
        try {
          if (hl && window.hljs.getLanguage(hl)) {
            code.innerHTML = window.hljs.highlight(source, { language: hl, ignoreIllegals: true }).value;
          } else {
            code.textContent = source;
          }
          code.classList.add('hljs');
        } catch (e) { code.textContent = source; }
      }
      var block = document.createElement('div'); block.className = 'code-block';
      var head = document.createElement('div'); head.className = 'code-head';
      var label = document.createElement('span'); label.textContent = lang || 'text';
      var btn = document.createElement('button'); btn.className = 'code-copy'; btn.type = 'button'; btn.textContent = 'Copy';
      btn.setAttribute('aria-label', 'Copy code');
      btn.addEventListener('click', function () { copyText(source, btn); });
      head.appendChild(label); head.appendChild(btn);
      var body = document.createElement('div'); body.className = 'code-body';
      var gutter = document.createElement('div'); gutter.className = 'gutter'; gutter.setAttribute('aria-hidden', 'true');
      var lines = source.split('\n').length, nums = [];
      for (var i = 1; i <= lines; i++) nums.push(i);
      gutter.textContent = nums.join('\n');
      pre.parentNode.replaceChild(block, pre);
      body.appendChild(gutter); body.appendChild(pre);
      block.appendChild(head); block.appendChild(body);
    });
    return mermaidNodes;
  }

  function headings(root, math) {
    var toc = [];
    Array.prototype.slice.call(root.querySelectorAll('h1, h2, h3, h4, h5, h6')).forEach(function (h, i) {
      var id = 'h-' + i;
      h.id = id;
      toc.push({ level: +h.tagName.charAt(1), text: plainWithMath(h.textContent, math).trim(), id: id });
    });
    return toc;
  }

  function wordCount(text) {
    var m = text.match(/[\p{L}\p{N}]+/gu);
    return m ? m.length : 0;
  }

  /* ---------- public API (called from Kotlin) ---------- */
  function applyStyle(style) {
    if (!style) return;
    var root = document.documentElement.style;
    Object.keys(style.vars || {}).forEach(function (k) { root.setProperty(k, style.vars[k]); });
    var link = document.getElementById('hljs-theme');
    if (link && style.codeTheme) link.setAttribute('href', 'hljs/' + style.codeTheme);
    document.body.classList.toggle('line-numbers', !!style.lineNumbers);
    document.body.classList.toggle('dark', !!style.dark);
    window.__mfDark = !!style.dark;
  }

  function render(payload) {
    var token = ++renderToken;
    var content = document.getElementById('content');
    var math = payload.math || [];
    try {
      applyStyle(payload.style);
      var tpl = document.createElement('template');
      tpl.innerHTML = parser(payload.softBreaks).render(payload.markdown || '');
      var frag = tpl.content;
      sanitize(frag);
      var toc = headings(frag, math);
      var mathCount = insertMath(frag, math);
      callouts(frag);
      taskLists(frag);
      wrapTables(frag);
      var mermaidNodes = codeBlocks(frag);
      content.innerHTML = '';
      content.appendChild(frag);
      var info = { toc: toc, words: wordCount(content.textContent), math: mathCount, diagrams: mermaidNodes.length };
      try { if (bridge && bridge.onRendered) bridge.onRendered(JSON.stringify(info)); } catch (e) { console.log('MarkForge bridge: ' + e); }

      var jobs = [];
      if (mathCount > 0) {
        jobs.push(ensureMathJax().then(function () {
          if (token !== renderToken) return;
          window.MathJax.typesetClear();
          return window.MathJax.typesetPromise([content]).then(function () {
            Array.prototype.slice.call(content.querySelectorAll('.math.pending')).forEach(function (s) { s.classList.remove('pending'); });
          });
        }));
      }
      if (mermaidNodes.length > 0) {
        jobs.push(ensureMermaid(window.__mfDark).then(function (mermaid) {
          if (token !== renderToken) return;
          return mermaid.run({ nodes: mermaidNodes, suppressErrors: true });
        }).catch(function () {
          mermaidNodes.forEach(function (n) {
            if (n.querySelector('svg')) return;
            var pre = document.createElement('pre'); var code = document.createElement('code');
            code.textContent = n.getAttribute('data-source'); pre.appendChild(code);
            var note = document.createElement('div'); note.className = 'mermaid-error'; note.textContent = 'This diagram could not be drawn.';
            n.innerHTML = ''; n.appendChild(note); n.appendChild(pre);
          });
        }));
      }
      Promise.all(jobs).then(function () {
        if (token === renderToken && bridge && bridge.onTypeset) bridge.onTypeset();
      }).catch(function (e) { if (bridge && bridge.onError) bridge.onError(String(e && e.message || e)); });
      // Returned straight to evaluateJavascript's callback as well, so the app hears about the
      // render even if the JS bridge call doesn't arrive.
      return info;
    } catch (e) {
      console.log('MarkForge render error: ' + (e && e.message || e));
      if (bridge && bridge.onError) bridge.onError(String(e && e.message || e));
      return { toc: [], words: 0, math: 0, diagrams: 0, error: String(e && e.message || e) };
    }
  }

  function scrollToHeading(id) {
    var el = document.getElementById(id);
    if (!el) return;
    var inset = parseFloat(getComputedStyle(document.documentElement).getPropertyValue('--top-inset')) || 0;
    window.scrollTo({ top: el.getBoundingClientRect().top + window.pageYOffset - inset - 12, behavior: 'smooth' });
  }

  window.MF = {
    render: render,
    applyStyle: applyStyle,
    scrollToHeading: scrollToHeading,
    setLineNumbers: function (on) { document.body.classList.toggle('line-numbers', !!on); },
    _internal: { insertMath: insertMath, texFor: texFor, sanitize: sanitize }
  };
  if (bridge && bridge.onReady) document.addEventListener('DOMContentLoaded', function () { bridge.onReady(); });
})();
