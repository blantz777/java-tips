// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Brian Lantz

'use strict';
const $ = (id) => document.getElementById(id);
const api = (path, options) => fetch('api/' + path, options);

function button(label, cls, action) {
  const b = document.createElement('button');
  b.textContent = label;
  b.className = cls;
  b.addEventListener('click', action);
  $('buttons').appendChild(b);
}

async function send(tip, path, body) {
  const reason = $('reason').value.trim();
  const options = { method: 'POST', headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(Object.assign({ reason }, body)) };
  const r = await api('tips/' + tip.id + '/' + path, options);
  $('reason').value = '';
  if (!r.ok && r.status !== 204) {
    $('status').textContent = 'That did not work: ' + (await r.text());
  }
  await load();
}

function fileName(tip, ext) {
  return 'java-tip-' + tip.day + '-' + tip.topicId + '.' + ext;
}

function link(label, href, name) {
  const a = document.createElement('a');
  a.textContent = label;
  a.href = href;
  if (name) { a.download = name; }
  return a;
}

function downloads(tip) {
  const links = [
    link('Download image', 'api/tips/' + tip.id + '/poster.png', fileName(tip, 'png')),
    link('Download text', 'api/tips/' + tip.id + '/post.txt', fileName(tip, 'txt'))];
  if (tip.content && tip.content.proof && tip.content.proof.length) {
    links.push(link('Download proof (run it with java)', 'api/tips/' + tip.id + '/proof.java',
      fileName(tip, 'java').replace('.java', '-proof.java')));
  }
  $('downloads').replaceChildren(...links);
}

async function view(id) {
  const r = await api('tips/' + id);
  if (r.ok) { show(await r.json(), true); window.scrollTo(0, 0); }
}

function show(tip, viewing) {
  $('tip').hidden = false;
  $('title').textContent = tip.title;
  $('point').textContent = tip.point;
  $('note').textContent = tip.problem || '';
  $('buttons').replaceChildren();
  const drawn = tip.status === 'DRAWN' || tip.status === 'POSTED';
  $('poster').hidden = !drawn;
  $('post').hidden = !drawn;
  $('downloads').hidden = !drawn;
  if (drawn) {
    downloads(tip);
    $('poster').src = 'api/tips/' + tip.id + '/poster.png?' + tip.posterVetoes.length;
    api('tips/' + tip.id + '/post.txt').then((r) => r.text()).then((t) => { $('post').textContent = t; });
  }
  if (viewing) {
    $('reasonRow').hidden = true;
    $('status').textContent = 'An earlier tip (' + tip.day + '): ' + tip.status.toLowerCase() + '.';
    button('Back to today', 'go', load);
    return;
  }
  const asking = tip.status === 'SUGGESTED' || tip.status === 'DRAWN';
  $('reasonRow').hidden = !asking;
  const labels = {
    SUGGESTED: 'Waiting for you: accept this tip or veto it.',
    WRITING: 'Writing and checking the poster…',
    DRAWN: 'The poster is ready: post it, or veto it.',
    FAILED: 'Writing failed.',
    POSTED: 'Posted.',
  };
  $('status').textContent = labels[tip.status];
  if (tip.status === 'SUGGESTED') {
    button('Accept', 'go', () => send(tip, 'accept', {}));
    button('Veto', 'no', () => send(tip, 'veto', {}));
  } else if (tip.status === 'DRAWN') {
    button('I posted it', 'go', () => send(tip, 'posted', {}));
    button('Veto: draw it again', 'no', () => send(tip, 'poster-veto', { redraw: true }));
    button('Veto: another tip', 'no', () => send(tip, 'poster-veto', { redraw: false }));
  } else if (tip.status === 'FAILED') {
    button('Try again', 'go', () => send(tip, 'retry', {}));
    button('Another tip', 'no', () => send(tip, 'poster-veto', { redraw: false }));
  } else if (tip.status === 'WRITING') {
    setTimeout(load, 5000);
  }
}

async function load() {
  const r = await api('today');
  if (r.status === 403) { $('status').textContent = 'This page is for the home network only.'; return; }
  if (r.status === 204) { $('status').textContent = 'The pool of tips is used up.'; $('tip').hidden = true; }
  else { show(await r.json()); }
  const list = await (await api('tips')).json();
  $('earlier').replaceChildren(...list.map((t) => {
    const li = document.createElement('li');
    const open = document.createElement('a');
    open.textContent = t.title;
    open.href = '#' + t.id;
    open.addEventListener('click', (e) => { e.preventDefault(); view(t.id); });
    li.append(t.day + ' · ', open, ' · ' + t.status.toLowerCase());
    if (t.status === 'DRAWN' || t.status === 'POSTED') {
      li.append(' · ', link('image', 'api/tips/' + t.id + '/poster.png', fileName(t, 'png')),
        ' · ', link('text', 'api/tips/' + t.id + '/post.txt', fileName(t, 'txt')));
    }
    return li;
  }));
}

async function proposals() {
  const list = await (await api('proposals')).json();
  $('proposed').replaceChildren(...list.map((p) => {
    const li = document.createElement('li');
    const t = p.topic;
    li.append(t.title + ' · ' + t.template + ', ' + t.area + ', level ' + t.level + ' — ' + t.point + ' ');
    for (const [label, path] of [['Accept', 'accept'], ['Reject', 'reject']]) {
      const b = document.createElement('button');
      b.type = 'button';
      b.textContent = label;
      b.addEventListener('click', async () => { await api('proposals/' + t.id + '/' + path, { method: 'POST' }); proposals(); });
      li.append(b, ' ');
    }
    return li;
  }));
}

$('ask').addEventListener('click', async () => {
  $('ask').disabled = true;
  $('askStatus').textContent = 'Asking the model…';
  const r = await api('proposals/ask', { method: 'POST' });
  $('askStatus').textContent = r.ok ? '' : (await r.json()).error;
  $('ask').disabled = false;
  proposals();
});

load();
proposals();
