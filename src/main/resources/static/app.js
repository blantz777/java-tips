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

function show(tip) {
  $('tip').hidden = false;
  $('title').textContent = tip.title;
  $('point').textContent = tip.point;
  $('note').textContent = tip.problem || '';
  $('buttons').replaceChildren();
  const drawn = tip.status === 'DRAWN' || tip.status === 'POSTED';
  $('poster').hidden = !drawn;
  $('post').hidden = !drawn;
  if (drawn) {
    $('poster').src = 'api/tips/' + tip.id + '/poster.png?' + tip.posterVetoes.length;
    api('tips/' + tip.id + '/post.txt').then((r) => r.text()).then((t) => { $('post').textContent = t; });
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
    li.textContent = t.day + ' · ' + t.title + ' · ' + t.status.toLowerCase();
    return li;
  }));
}

load();
