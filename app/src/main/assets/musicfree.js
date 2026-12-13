(function (W) {
  'use strict';

  /* ---------------- 宿主 HTTP 桥 ---------------- */
  var pending = W.__mfHttpPending || (W.__mfHttpPending = {});
  var seq = 0;
  W.__mfHttpResolve = function (id, status, text, headersJson, isBase64) {
    var p = pending[id];
    if (!p) return;
    delete pending[id];
    var headers = {};
    try {
      var raw = JSON.parse(headersJson || '{}') || {};
      for (var hk in raw) headers[String(hk).toLowerCase()] = raw[hk];
    } catch (e) { }
    if (status < 200 || status >= 300) { p.reject(new Error('http ' + status)); return; }
    if (isBase64 && text != null) {
      var bin = atob(text), bytes = new Uint8Array(bin.length);
      for (var i = 0; i < bin.length; i++) bytes[i] = bin.charCodeAt(i);
      p.resolve({ data: bytes, status: status, headers: headers, text: '' });
      return;
    }
    if (text == null) {
      p.resolve({ data: '', status: status, headers: headers, text: '' });
      return;
    }
    var data = text;
    try { data = JSON.parse(text); } catch (e) { }
    p.resolve({ data: data, status: status, headers: headers, text: text });
  };
  function http(url, method, headers, body, params, binary) {
    var u = String(url || '');
    var q = [];
    for (var k in (params || {})) {
      if (params[k] != null) q.push(encodeURIComponent(k) + '=' + encodeURIComponent(params[k]));
    }
    if (q.length) u += (u.indexOf('?') >= 0 ? '&' : '?') + q.join('&');
    return new Promise(function (resolve, reject) {
      var id = 'h' + (++seq);
      pending[id] = { resolve: resolve, reject: reject };
      MusicFreeHost.httpRequest(id, u, method, JSON.stringify(headers || {}), body == null ? null : body, !!binary);
    });
  }

  var axios = function (c) { return axios.request(c); };
  axios.request = function (c) {
    c = typeof c === 'string' ? { url: c } : (c || {});
    var m = (c.method || 'get').toUpperCase();
    var b = null;
    if (m !== 'GET' && m !== 'HEAD') b = typeof c.data === 'string' ? c.data : JSON.stringify(c.data == null ? {} : c.data);
    var rt = c.responseType;
    return http(c.url, m, c.headers || {}, b, c.params, rt === 'arraybuffer' || rt === 'stream' || rt === 'blob');
  };
  ['get', 'head', 'delete', 'options'].forEach(function (m) {
    axios[m] = function (u, c) { return axios.request(Object.assign({}, c || {}, { url: u, method: m.toUpperCase() })); };
  });
  ['post', 'put', 'patch'].forEach(function (m) {
    axios[m] = function (u, d, c) { return axios.request(Object.assign({}, c || {}, { url: u, method: m.toUpperCase(), data: d })); };
  });
  axios.all = function (l) { return Promise.all(l); };
  axios.spread = function (f) { return function (a) { return f.apply(null, a); }; };
  axios.create = function () { return axios; };
  axios.defaults = { headers: { common: {} } };
  axios.default = axios;

  W.fetch = function (u, init) {
    init = init || {};
    return http(u, init.method || 'GET', init.headers || {}, typeof init.body === 'string' ? init.body : null, null)
      .then(function (r) {
        return {
          ok: r.status >= 200 && r.status < 300, status: r.status,
          text: function () { return Promise.resolve(r.text); },
          json: function () { return Promise.resolve(r.data); }
        };
      });
  };

  /* ---------------- crypto ---------------- */
  function utf8Bytes(str) {
    var s = unescape(encodeURIComponent(String(str))), b = new Uint8Array(s.length);
    for (var i = 0; i < s.length; i++) b[i] = s.charCodeAt(i);
    return b;
  }
  function bytesUtf8(b) {
    var s = '';
    for (var i = 0; i < b.length; i++) s += String.fromCharCode(b[i]);
    return decodeURIComponent(escape(s));
  }
  function b64Bytes(str) {
    var bin = atob(String(str).replace(/[^A-Za-z0-9+/=]/g, '')), b = new Uint8Array(bin.length);
    for (var i = 0; i < bin.length; i++) b[i] = bin.charCodeAt(i);
    return b;
  }
  function bytesB64(b) {
    var s = '';
    for (var i = 0; i < b.length; i++) s += String.fromCharCode(b[i]);
    return btoa(s);
  }
  function hexBytes(str) {
    var s = String(str).replace(/[^0-9a-fA-F]/g, '');
    if (s.length % 2) s = '0' + s;
    var b = new Uint8Array(s.length / 2);
    for (var i = 0; i < b.length; i++) b[i] = parseInt(s.substr(i * 2, 2), 16);
    return b;
  }
  function bytesHex(b) {
    var s = '';
    for (var i = 0; i < b.length; i++) s += ('0' + b[i].toString(16)).slice(-2);
    return s;
  }

  function WordArray(words, sigBytes) {
    this.words = words || [];
    this.sigBytes = sigBytes == null ? this.words.length * 4 : sigBytes;
  }
  WordArray.prototype.toString = function (enc) {
    return (enc || CryptoJS.enc.Hex).stringify(this);
  };
  WordArray.prototype.concat = function (o) {
    var a = this.words, b = o.words, n = this.sigBytes, m = o.sigBytes;
    this.clamp();
    if (n % 4) {
      for (var i = 0; i < m; i++) {
        var x = (b[i >>> 2] >>> (24 - (i % 4) * 8)) & 0xff;
        a[(n + i) >>> 2] |= x << (24 - ((n + i) % 4) * 8);
      }
    } else {
      for (var j = 0; j < m; j += 4) a[(n + j) >>> 2] = b[j >>> 2];
    }
    this.sigBytes += m;
    return this;
  };
  WordArray.prototype.clamp = function () {
    var w = this.words, n = this.sigBytes;
    w[n >>> 2] &= 0xffffffff << (32 - (n % 4) * 8);
    w.length = Math.ceil(n / 4);
  };
  function wordsOf(bytes) {
    var w = [], i;
    for (i = 0; i < bytes.length; i++) w[i >>> 2] |= (bytes[i] & 0xff) << (24 - (i % 4) * 8);
    return w;
  }
  function bytesOf(wa) {
    var w = wa.words, n = wa.sigBytes, b = new Uint8Array(n);
    for (var i = 0; i < n; i++) b[i] = (w[i >>> 2] >>> (24 - (i % 4) * 8)) & 0xff;
    return b;
  }

  var enc = {
    Utf8: {
      parse: function (s) { var b = utf8Bytes(s); return new WordArray(wordsOf(b), b.length); },
      stringify: function (wa) { return bytesUtf8(bytesOf(wa)); }
    },
    Hex: {
      parse: function (s) { var b = hexBytes(s); return new WordArray(wordsOf(b), b.length); },
      stringify: function (wa) { return bytesHex(bytesOf(wa)); }
    },
    Base64: {
      parse: function (s) { var b = b64Bytes(s); return new WordArray(wordsOf(b), b.length); },
      stringify: function (wa) { return bytesB64(bytesOf(wa)); }
    },
    Latin1: {
      parse: function (s) {
        var b = new Uint8Array(s.length);
        for (var i = 0; i < s.length; i++) b[i] = s.charCodeAt(i) & 0xff;
        return new WordArray(wordsOf(b), b.length);
      },
      stringify: function (wa) {
        var b = bytesOf(wa), s = '';
        for (var i = 0; i < b.length; i++) s += String.fromCharCode(b[i]);
        return s;
      }
    }
  };

  function toBytes(value) {
    if (value == null) return new Uint8Array(0);
    if (value instanceof WordArray) return bytesOf(value);
    if (typeof value === 'string') return utf8Bytes(value);
    if (value.length != null) return new Uint8Array(value);
    return new Uint8Array(0);
  }

  /* MD5 */
  var MD5_S = [7, 12, 17, 22, 5, 9, 14, 20, 4, 11, 16, 23, 6, 10, 15, 21];
  var MD5_K = [];
  for (var mk = 0; mk < 64; mk++) MD5_K[mk] = Math.floor(Math.abs(Math.sin(mk + 1)) * 4294967296) | 0;
  function md5(str) {
    var bytes = typeof str === 'string' ? utf8Bytes(str) : toBytes(str);
    var n = bytes.length;
    var total = (((n + 8) >>> 6) + 1) * 16;
    var words = new Int32Array(total);
    for (var i = 0; i < n; i++) words[i >> 2] |= bytes[i] << ((i % 4) * 8);
    words[n >> 2] |= 0x80 << ((n % 4) * 8);
    words[total - 2] = (n * 8) | 0;
    words[total - 1] = Math.floor(n / 536870912);
    var a0 = 0x67452301, b0 = 0xefcdab89 | 0, c0 = 0x98badcfe | 0, d0 = 0x10325476;
    for (var off = 0; off < total; off += 16) {
      var A = a0, B = b0, C = c0, D = d0;
      for (var j = 0; j < 64; j++) {
        var F, g;
        if (j < 16) { F = (B & C) | (~B & D); g = j; }
        else if (j < 32) { F = (D & B) | (~D & C); g = (5 * j + 1) % 16; }
        else if (j < 48) { F = B ^ C ^ D; g = (3 * j + 5) % 16; }
        else { F = C ^ (B | ~D); g = (7 * j) % 16; }
        var t = (A + F + MD5_K[j] + words[off + g]) | 0;
        var s = MD5_S[(j >> 4) * 4 + (j % 4)];
        A = D; D = C; C = B;
        B = (B + ((t << s) | (t >>> (32 - s)))) | 0;
      }
      a0 = (a0 + A) | 0; b0 = (b0 + B) | 0; c0 = (c0 + C) | 0; d0 = (d0 + D) | 0;
    }
    var out = new Uint8Array(16);
    [a0, b0, c0, d0].forEach(function (v, k) {
      out[k * 4] = v & 0xff;
      out[k * 4 + 1] = (v >>> 8) & 0xff;
      out[k * 4 + 2] = (v >>> 16) & 0xff;
      out[k * 4 + 3] = (v >>> 24) & 0xff;
    });
    return new WordArray(wordsOf(out), out.length);
  }

  /* AES (ECB/CBC) */
  var SBOX = new Uint8Array(256), INV = new Uint8Array(256), RCON = [0, 1, 2, 4, 8, 16, 32, 64, 128, 27, 54];
  function gmul(a, b) {
    var p = 0;
    for (var i = 0; i < 8; i++) {
      if (b & 1) p ^= a;
      var hi = a & 0x80;
      a = (a << 1) & 0xff;
      if (hi) a ^= 0x1b;
      b >>= 1;
    }
    return p;
  }
  (function () {
    function rotl8(x, n) { return ((x << n) | (x >>> (8 - n))) & 0xff; }
    for (var x = 0; x < 256; x++) {
      var inv = 0;
      for (var y = 1; y < 256; y++) if (gmul(x, y) === 1) { inv = y; break; }
      SBOX[x] = (inv ^ rotl8(inv, 1) ^ rotl8(inv, 2) ^ rotl8(inv, 3) ^ rotl8(inv, 4) ^ 0x63) & 0xff;
      INV[SBOX[x]] = x;
    }
  })();
  function subBytes(s, inv) {
    for (var i = 0; i < 16; i++) s[i] = inv ? INV[s[i]] : SBOX[s[i]];
  }
  function shiftRows(s, inv) {
    var t = s.slice();
    for (var r = 1; r < 4; r++) {
      for (var c = 0; c < 4; c++) {
        var from = inv ? (c - r + 4) % 4 : (c + r) % 4;
        s[r + c * 4] = t[r + from * 4];
      }
    }
  }
  function mixColumns(s, inv) {
    var m = inv ? [14, 11, 13, 9] : [2, 3, 1, 1];
    for (var c = 0; c < 4; c++) {
      var a0 = s[c * 4], a1 = s[c * 4 + 1], a2 = s[c * 4 + 2], a3 = s[c * 4 + 3];
      s[c * 4] = gmul(a0, m[0]) ^ gmul(a1, m[1]) ^ gmul(a2, m[2]) ^ gmul(a3, m[3]);
      s[c * 4 + 1] = gmul(a0, m[3]) ^ gmul(a1, m[0]) ^ gmul(a2, m[1]) ^ gmul(a3, m[2]);
      s[c * 4 + 2] = gmul(a0, m[2]) ^ gmul(a1, m[3]) ^ gmul(a2, m[0]) ^ gmul(a3, m[1]);
      s[c * 4 + 3] = gmul(a0, m[1]) ^ gmul(a1, m[2]) ^ gmul(a2, m[3]) ^ gmul(a3, m[0]);
    }
  }
  function expandKey(key) {
    var nk = key.length / 4, nr = nk + 6, w = [], i;
    for (i = 0; i < nk; i++) w[i] = [key[i * 4], key[i * 4 + 1], key[i * 4 + 2], key[i * 4 + 3]];
    for (i = nk; i < 4 * (nr + 1); i++) {
      var t = w[i - 1].slice();
      if (i % nk === 0) {
        t = [SBOX[t[1]] ^ RCON[i / nk], SBOX[t[2]], SBOX[t[3]], SBOX[t[0]]];
      } else if (nk > 6 && i % nk === 4) {
        t = [SBOX[t[0]], SBOX[t[1]], SBOX[t[2]], SBOX[t[3]]];
      }
      w[i] = [w[i - nk][0] ^ t[0], w[i - nk][1] ^ t[1], w[i - nk][2] ^ t[2], w[i - nk][3] ^ t[3]];
    }
    return { w: w, nr: nr };
  }
  function addRoundKey(s, ks, round) {
    for (var c = 0; c < 4; c++) {
      var kw = ks.w[round * 4 + c];
      s[c * 4] ^= kw[0];
      s[c * 4 + 1] ^= kw[1];
      s[c * 4 + 2] ^= kw[2];
      s[c * 4 + 3] ^= kw[3];
    }
  }
  function aesBlock(block, ks, decrypt) {
    var s = block.slice(), round;
    if (!decrypt) {
      addRoundKey(s, ks, 0);
      for (round = 1; round < ks.nr; round++) {
        subBytes(s); shiftRows(s); mixColumns(s); addRoundKey(s, ks, round);
      }
      subBytes(s); shiftRows(s); addRoundKey(s, ks, ks.nr);
      return s;
    }
    addRoundKey(s, ks, ks.nr);
    for (round = ks.nr - 1; round > 0; round--) {
      shiftRows(s, true); subBytes(s, true); addRoundKey(s, ks, round); mixColumns(s, true);
    }
    shiftRows(s, true); subBytes(s, true); addRoundKey(s, ks, 0);
    return s;
  }
  function aesCrypt(data, key, cfg, decrypt) {
    cfg = cfg || {};
    var mode = cfg.mode || MODE_CBC, pad = cfg.padding || PAD_PKCS7;
    var kb = toBytes(key);
    if (kb.length !== 16 && kb.length !== 24 && kb.length !== 32) kb = utf8Bytes(String(key));
    var ks = expandKey(kb);
    var iv = toBytes(cfg.iv || new WordArray([]));
    var input = data.slice();
    if (!decrypt) {
      var rest = input.length % 16;
      if (pad === PAD_PKCS7) {
        var padN = 16 - rest;
        var padded = new Uint8Array(input.length + padN);
        padded.set(input);
        for (var i = 0; i < padN; i++) padded[input.length + i] = padN;
        input = padded;
      } else if (rest && pad === PAD_ZERO) {
        var zeroed = new Uint8Array(input.length + (16 - rest));
        zeroed.set(input);
        input = zeroed;
      } else if (rest) {
        var raw = new Uint8Array(input.length + (16 - rest));
        raw.set(input);
        input = raw;
      }
    }
    if (input.length % 16) return new WordArray([]);
    var result = new Uint8Array(input.length);
    var prev = iv.length >= 16 ? iv.slice(0, 16) : new Uint8Array(16);
    for (var off = 0; off < input.length; off += 16) {
      var block = [];
      for (var k = 0; k < 16; k++) block[k] = input[off + k];
      if (mode === MODE_CBC && !decrypt) for (var v = 0; v < 16; v++) block[v] ^= prev[v];
      var outBlock = aesBlock(block, ks, decrypt);
      if (mode === MODE_CBC && decrypt) for (var u = 0; u < 16; u++) outBlock[u] ^= prev[u];
      for (var j = 0; j < 16; j++) result[off + j] = outBlock[j];
      prev = decrypt ? input.slice(off, off + 16) : Uint8Array.from(outBlock);
    }
    if (decrypt && result.length) {
      if (pad === PAD_PKCS7) {
        var last = result[result.length - 1];
        if (last > 0 && last <= 16 && last <= result.length) result = result.slice(0, result.length - last);
      } else if (pad === PAD_ZERO) {
        while (result.length && result[result.length - 1] === 0) result = result.slice(0, result.length - 1);
      }
    }
    return new WordArray(wordsOf(result), result.length);
  }

  var MODE_CBC = { name: 'cbc' }, MODE_ECB = { name: 'ecb' };
  var PAD_PKCS7 = { name: 'pkcs7' }, PAD_NONE = { name: 'none' }, PAD_ZERO = { name: 'zero' };

  function cipherFacade() {
    return {
      encrypt: function (message, key, cfg) {
        var bytes = message instanceof WordArray ? bytesOf(message) : toBytes(message);
        var out = aesCrypt(bytes, key, cfg, false);
        return {
          ciphertext: out,
          toString: function (encoder) { return (encoder || enc.Base64).stringify(out); }
        };
      },
      decrypt: function (cipher, key, cfg) {
        var bytes;
        if (cipher instanceof WordArray) bytes = bytesOf(cipher);
        else if (cipher && cipher.ciphertext) bytes = bytesOf(cipher.ciphertext);
        else bytes = toBytes(cipher);
        return aesCrypt(bytes, key, cfg, true);
      }
    };
  }
  var AES = cipherFacade();

  var CryptoJS = {
    MD5: function (v) { return typeof v === 'string' ? md5(v) : md5(toBytes(v)); },
    HmacMD5: function (m, k) {
      var kb = toBytes(k), mb = toBytes(m);
      if (kb.length > 64) kb = bytesOf(md5(kb));
      var ipad = new Uint8Array(64), opad = new Uint8Array(64), i;
      for (i = 0; i < 64; i++) { ipad[i] = (kb[i] || 0) ^ 0x36; opad[i] = (kb[i] || 0) ^ 0x5c; }
      var inner = new Uint8Array(64 + mb.length);
      inner.set(ipad); inner.set(mb, 64);
      var innerHash = bytesOf(md5(inner));
      var outer = new Uint8Array(64 + 16);
      outer.set(opad); outer.set(innerHash, 64);
      return md5(outer);
    },
    AES: AES,
    enc: enc,
    mode: { CBC: MODE_CBC, ECB: MODE_ECB },
    pad: { Pkcs7: PAD_PKCS7, NoPadding: PAD_NONE, ZeroPadding: PAD_ZERO },
    lib: { WordArray: WordArray },
    algo: {},
    format: {}
  };

  /* ---------------- 其余模块（按需实例化） ---------------- */
  var he = (function () {
    var T = {
      amp: '&', lt: '<', gt: '>', quot: '"', apos: "'", nbsp: '\u00a0', copy: '\u00a9', reg: '\u00ae',
      hellip: '\u2026', mdash: '\u2014', ndash: '\u2013', ldquo: '\u201c', rdquo: '\u201d',
      lsquo: '\u2018', rsquo: '\u2019', middot: '\u00b7', times: '\u00d7', divide: '\u00f7',
      deg: '\u00b0', yen: '\u00a5', euro: '\u20ac', pound: '\u00a3', sect: '\u00a7', bull: '\u2022',
      laquo: '\u00ab', raquo: '\u00bb', iexcl: '\u00a1', iquest: '\u00bf', cent: '\u00a2'
    };
    function dec(s) {
      if (s == null) return s;
      s = String(s);
      if (s.indexOf('&') < 0) return s;
      s = s.replace(/&#[xX]([0-9a-fA-F]+);/g, function (m0, h) { var c = parseInt(h, 16); return c >= 0 && c <= 0x10ffff ? String.fromCodePoint(c) : m0; });
      s = s.replace(/&#([0-9]+);/g, function (m0, d) { var c = parseInt(d, 10); return c >= 0 && c <= 0x10ffff ? String.fromCodePoint(c) : m0; });
      return s.replace(/&([a-zA-Z][a-zA-Z0-9]{1,31});/g, function (m0, n) { return T[n] == null ? m0 : T[n]; });
    }
    function en(s) {
      if (s == null) return s;
      return String(s).replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;').replace(/'/g, '&#39;');
    }
    return { decode: dec, decodeStrict: dec, unescape: dec, escape: en, encode: en, encodeStrict: en };
  })();

  var qs = {
    stringify: function (obj) {
      var parts = [];
      for (var k in (obj || {})) {
        if (!Object.prototype.hasOwnProperty.call(obj, k)) continue;
        var v = obj[k];
        if (v == null) continue;
        if (Array.isArray(v)) {
          for (var i = 0; i < v.length; i++) parts.push(encodeURIComponent(k) + '=' + encodeURIComponent(v[i] == null ? '' : v[i]));
        } else if (typeof v === 'object') {
          for (var sk in v) parts.push(encodeURIComponent(k + '[' + sk + ']') + '=' + encodeURIComponent(v[sk] == null ? '' : v[sk]));
        } else parts.push(encodeURIComponent(k) + '=' + encodeURIComponent(v));
      }
      return parts.join('&');
    },
    parse: function (str) {
      var out = {};
      if (str == null) return out;
      var s = String(str).replace(/^[?#]/, '');
      if (!s) return out;
      var pairs = s.split('&');
      for (var i = 0; i < pairs.length; i++) {
        if (!pairs[i]) continue;
        var idx = pairs[i].indexOf('=');
        var k = idx < 0 ? pairs[i] : pairs[i].slice(0, idx);
        var v = idx < 0 ? '' : pairs[i].slice(idx + 1);
        try { k = decodeURIComponent(k.replace(/\+/g, ' ')); v = decodeURIComponent(v.replace(/\+/g, ' ')); } catch (e) { }
        if (Object.prototype.hasOwnProperty.call(out, k)) {
          if (Array.isArray(out[k])) out[k].push(v); else out[k] = [out[k], v];
        } else out[k] = v;
      }
      return out;
    }
  };

  var Buffer = (function () {
    function fromBytes(b) {
      return {
        length: b.length, _b: b,
        toString: function (e) {
          e = (e || 'utf8').toLowerCase();
          if (e === 'base64') return bytesB64(b);
          if (e === 'hex') return bytesHex(b);
          return bytesUtf8(b);
        },
        slice: function (a, c) { return fromBytes(b.slice(a, c)); }
      };
    }
    return {
      from: function (v, e) {
        if (typeof v === 'string') {
          e = (e || 'utf8').toLowerCase();
          if (e === 'base64') return fromBytes(b64Bytes(v));
          if (e === 'hex') return fromBytes(hexBytes(v));
          return fromBytes(utf8Bytes(v));
        }
        if (v && v._b) return fromBytes(v._b);
        if (v && typeof v.length === 'number') return fromBytes(new Uint8Array(v));
        return fromBytes(new Uint8Array(0));
      },
      alloc: function (n) { return fromBytes(new Uint8Array(n || 0)); },
      isBuffer: function () { return false; },
      byteLength: function (v) { return v && v.length ? v.length : 0; }
    };
  })();

  var cheerio = (function () {
    function make(source) {
      var doc;
      try { doc = new DOMParser().parseFromString(source == null ? '' : String(source), 'text/html'); }
      catch (e) { doc = document.implementation.createHTMLDocument(''); }
      function wrap(list) {
        var o = { length: list.length };
        for (var i = 0; i < list.length; i++) o[i] = list[i];
        o.each = function (fn) { for (var i2 = 0; i2 < o.length; i2++) fn.call(o[i2], i2, o[i2]); return o; };
        o.map = function (fn) {
          var out = [];
          for (var i2 = 0; i2 < o.length; i2++) { var v = fn.call(o[i2], i2, o[i2]); if (v != null) out.push(v); }
          return { length: out.length, get: function () { return out; }, toArray: function () { return out; } };
        };
        o.get = function (i2) {
          if (i2 == null) { var all = []; for (var k = 0; k < o.length; k++) all.push(o[k]); return all; }
          return o[i2];
        };
        o.toArray = function () { return o.get(); };
        o.eq = function (i2) { var j = i2 < 0 ? o.length + i2 : i2; return j >= 0 && j < o.length ? wrap([o[j]]) : wrap([]); };
        o.first = function () { return o.eq(0); };
        o.last = function () { return o.eq(o.length - 1); };
        o.slice = function (a, b) { return wrap(o.get().slice(a, b)); };
        o.find = function (sel) {
          var out = [];
          for (var i2 = 0; i2 < o.length; i2++) {
            var n = o[i2];
            if (n && n.querySelectorAll) { var f = n.querySelectorAll(sel); for (var k = 0; k < f.length; k++) out.push(f[k]); }
          }
          return wrap(out);
        };
        o.filter = function (sel) {
          var out = [];
          for (var i2 = 0; i2 < o.length; i2++) { var n = o[i2]; if (n && n.matches && n.matches(sel)) out.push(n); }
          return wrap(out);
        };
        o.children = function (sel) {
          var out = [];
          for (var i2 = 0; i2 < o.length; i2++) {
            var c = o[i2] && o[i2].children ? o[i2].children : [];
            for (var k = 0; k < c.length; k++) if (!sel || (c[k].matches && c[k].matches(sel))) out.push(c[k]);
          }
          return wrap(out);
        };
        o.parent = function () {
          var out = [];
          for (var i2 = 0; i2 < o.length; i2++) { var p = o[i2] && o[i2].parentElement; if (p && out.indexOf(p) < 0) out.push(p); }
          return wrap(out);
        };
        o.parents = function (sel) {
          var out = [];
          for (var i2 = 0; i2 < o.length; i2++) {
            var p = o[i2] && o[i2].parentElement;
            while (p) { if (!sel || (p.matches && p.matches(sel))) out.push(p); p = p.parentElement; }
          }
          return wrap(out);
        };
        o.closest = function (sel) {
          var out = [];
          for (var i2 = 0; i2 < o.length; i2++) {
            var p = o[i2];
            while (p && p.matches) { if (p.matches(sel)) { out.push(p); break; } p = p.parentElement; }
          }
          return wrap(out);
        };
        o.next = function () { var out = []; for (var i2 = 0; i2 < o.length; i2++) { var n = o[i2] && o[i2].nextElementSibling; if (n) out.push(n); } return wrap(out); };
        o.prev = function () { var out = []; for (var i2 = 0; i2 < o.length; i2++) { var n = o[i2] && o[i2].previousElementSibling; if (n) out.push(n); } return wrap(out); };
        o.siblings = function () {
          var out = [];
          for (var i2 = 0; i2 < o.length; i2++) {
            var p = o[i2] && o[i2].parentElement;
            if (!p) continue;
            for (var k = 0; k < p.children.length; k++) if (p.children[k] !== o[i2]) out.push(p.children[k]);
          }
          return wrap(out);
        };
        o.text = function () {
          var s = '';
          for (var i2 = 0; i2 < o.length; i2++) {
            var n = o[i2];
            if (!n) continue;
            s += n.nodeType === 9 ? (n.documentElement ? n.documentElement.textContent : '') : (n.textContent || '');
          }
          return s;
        };
        o.html = function () {
          if (!o.length) return null;
          var n = o[0];
          if (n.nodeType === 9) return n.documentElement ? n.documentElement.outerHTML : '';
          return n.innerHTML || '';
        };
        o.attr = function (k, v) {
          if (v === undefined) {
            if (!o.length) return undefined;
            var n = o[0];
            if (n.nodeType === 9) return undefined;
            return n.getAttribute ? n.getAttribute(k) : undefined;
          }
          for (var i2 = 0; i2 < o.length; i2++) if (o[i2].setAttribute) o[i2].setAttribute(k, v);
          return o;
        };
        o.prop = function (k, v) {
          if (v === undefined) return o.length ? o[0][k] : undefined;
          for (var i2 = 0; i2 < o.length; i2++) o[i2][k] = v;
          return o;
        };
        o.val = function (v) {
          if (v === undefined) {
            if (!o.length) return undefined;
            var n = o[0];
            return n.value !== undefined ? n.value : (n.getAttribute ? n.getAttribute('value') : undefined);
          }
          for (var i2 = 0; i2 < o.length; i2++) o[i2].value = v;
          return o;
        };
        o.data = function (k) {
          if (!o.length) return undefined;
          var n = o[0];
          if (!k) return n.dataset ? Object.assign({}, n.dataset) : {};
          if (n.dataset) return n.dataset[k];
          var d = n.getAttribute ? n.getAttribute('data-' + k) : null;
          return d == null ? undefined : d;
        };
        o.hasClass = function (c) { return o.length && o[0].classList ? o[0].classList.contains(c) : false; };
        o.is = function (sel) { for (var i2 = 0; i2 < o.length; i2++) { var n = o[i2]; if (n && n.matches && n.matches(sel)) return true; } return false; };
        o.addClass = function (c) { for (var i2 = 0; i2 < o.length; i2++) if (o[i2].classList) o[i2].classList.add(c); return o; };
        o.removeClass = function (c) { for (var i2 = 0; i2 < o.length; i2++) if (o[i2].classList) o[i2].classList.remove(c); return o; };
        o.remove = function () { for (var i2 = 0; i2 < o.length; i2++) if (o[i2].parentNode) o[i2].parentNode.removeChild(o[i2]); return o; };
        o.empty = function () { for (var i2 = 0; i2 < o.length; i2++) o[i2].innerHTML = ''; return o; };
        o.append = function (v) {
          for (var i2 = 0; i2 < o.length; i2++) if (o[i2].insertAdjacentHTML) o[i2].insertAdjacentHTML('beforeend', typeof v === 'string' ? v : String(v));
          return o;
        };
        o.toString = function () { return o.html() || ''; };
        return o;
      }
      function splitPseudo(sel) {
        var filters = [], guard = 0;
        while (guard++ < 8) {
          var m = /(:eq\(\s*-?\d+\s*\)|:first|:last|:contains\([\s\S]*\))\s*$/.exec(sel);
          if (!m) break;
          filters.unshift(m[1]);
          sel = sel.slice(0, m.index);
          if (!sel) break;
        }
        return { sel: sel, filters: filters };
      }
      function applyPseudo(arr, f) {
        if (f === ':first') return arr.length ? [arr[0]] : [];
        if (f === ':last') return arr.length ? [arr[arr.length - 1]] : [];
        var m = /^:eq\(\s*(-?\d+)\s*\)$/.exec(f);
        if (m) { var i2 = parseInt(m[1], 10); var j = i2 < 0 ? arr.length + i2 : i2; return j >= 0 && j < arr.length ? [arr[j]] : []; }
        m = /^:contains\(([\s\S]*)\)$/.exec(f);
        if (m) { var t = m[1].replace(/^["']|["']$/g, ''); return arr.filter(function (n) { return (n.textContent || '').indexOf(t) >= 0; }); }
        return arr;
      }
      function q(input, ctx) {
        if (input == null) return wrap([]);
        if (typeof input === 'string') {
          var s = input.trim();
          if (!s) return wrap([]);
          if (s.charAt(0) === '<') {
            var t = doc.createElement('template');
            t.innerHTML = s;
            var nodes = [], src = t.content ? t.content.childNodes : [];
            for (var i2 = 0; i2 < src.length; i2++) nodes.push(src[i2]);
            return wrap(nodes);
          }
          var root = ctx && ctx.nodeType ? ctx : doc;
          var sp = splitPseudo(s), arr = [];
          try { var f = root.querySelectorAll(sp.sel || '*'); for (var k = 0; k < f.length; k++) arr.push(f[k]); } catch (e) { arr = []; }
          for (var d = 0; d < sp.filters.length; d++) arr = applyPseudo(arr, sp.filters[d]);
          return wrap(arr);
        }
        if (input.nodeType) return wrap([input]);
        if (typeof input.length === 'number') {
          var out = [];
          for (var j = 0; j < input.length; j++) if (input[j] && input[j].nodeType) out.push(input[j]);
          return wrap(out);
        }
        return wrap([]);
      }
      q.root = function () { return wrap([doc]); };
      q.html = function () { return doc.documentElement ? doc.documentElement.outerHTML : ''; };
      q.text = function () { return doc.documentElement ? doc.documentElement.textContent : ''; };
      q.find = function (sel) { return q(sel); };
      return q;
    }
    return {
      load: function (html) { return make(html); },
      html: function (html) { return make(html).html(); },
      text: function (html) { return make(html).text(); }
    };
  })();

  function pad2(n, w) { var s = String(n); while (s.length < w) s = '0' + s; return s; }
  var MONTHS = ['January', 'February', 'March', 'April', 'May', 'June', 'July', 'August', 'September', 'October', 'November', 'December'];
  var DAYS = ['Sunday', 'Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday'];
  function unit(u) {
    if (u == null) return 'ms';
    u = String(u);
    if (u === 'M') return 'month';
    if (u === 'ms') return 'ms';
    u = u.toLowerCase();
    return ({ y: 'year', w: 'week', d: 'day', h: 'hour', m: 'minute', s: 'second' })[u] ||
      (u.charAt(u.length - 1) === 's' ? u.slice(0, -1) : u);
  }
  function shift(ms, n, u) {
    var d = new Date(ms);
    switch (unit(u)) {
      case 'year': d.setFullYear(d.getFullYear() + n); break;
      case 'month': d.setMonth(d.getMonth() + n); break;
      case 'week': d.setDate(d.getDate() + n * 7); break;
      case 'day': d.setDate(d.getDate() + n); break;
      case 'hour': d.setHours(d.getHours() + n); break;
      case 'minute': d.setMinutes(d.getMinutes() + n); break;
      case 'second': d.setSeconds(d.getSeconds() + n); break;
      default: d.setTime(d.getTime() + n);
    }
    return d.getTime();
  }
  function fmt(ms, f) {
    var d = new Date(ms);
    if (isNaN(d.getTime())) return 'Invalid Date';
    var Y = d.getFullYear(), M = d.getMonth() + 1, D = d.getDate(), H = d.getHours(),
      Mi = d.getMinutes(), S = d.getSeconds(), Ms = d.getMilliseconds(), dow = d.getDay();
    var tzo = -d.getTimezoneOffset();
    var map = {
      YYYY: String(Y), YY: String(Y).slice(2),
      MMMM: MONTHS[d.getMonth()], MMM: MONTHS[d.getMonth()].slice(0, 3),
      MM: pad2(M, 2), M: String(M), DD: pad2(D, 2), D: String(D),
      dddd: DAYS[dow], ddd: DAYS[dow].slice(0, 3),
      HH: pad2(H, 2), H: String(H), mm: pad2(Mi, 2), m: String(Mi),
      ss: pad2(S, 2), s: String(S), SSS: pad2(Ms, 3), SS: pad2(Math.floor(Ms / 10), 2), S: String(Ms),
      A: H < 12 ? 'AM' : 'PM', a: H < 12 ? 'am' : 'pm',
      Z: (tzo >= 0 ? '+' : '-') + pad2(Math.floor(Math.abs(tzo) / 60), 2) + ':' + pad2(Math.abs(tzo) % 60, 2)
    };
    return String(f == null ? '' : f).replace(/\[[^\]]*\]|YYYY|YY|MMMM|MMM|MM|M|DD|D|dddd|ddd|HH|H|mm|m|ss|s|SSS|SS|S|A|a|Z/g,
      function (k) { if (k.charAt(0) === '[') return k.slice(1, -1); return map[k] != null ? map[k] : k; });
  }
  function dayjs(input) {
    var ms;
    if (input == null) ms = Date.now();
    else if (input instanceof Date) ms = input.getTime();
    else if (typeof input === 'number') ms = input < 1e11 ? input * 1000 : input;
    else if (typeof input === 'object' && input._ms != null) ms = input._ms;
    else ms = new Date(input).getTime();
    var d = new Date(ms);
    return {
      _ms: ms,
      valueOf: function () { return ms; },
      unix: function () { return Math.floor(ms / 1000); },
      toDate: function () { return new Date(ms); },
      toISOString: function () { return d.toISOString(); },
      toString: function () { return d.toString(); },
      isValid: function () { return !isNaN(ms); },
      clone: function () { return dayjs(ms); },
      format: function (f) { return fmt(ms, f); },
      add: function (n, u) { return dayjs(shift(ms, n, u)); },
      subtract: function (n, u) { return dayjs(shift(ms, -n, u)); },
      diff: function (o, u) {
        var t = o && o._ms != null ? o._ms : new Date(o).getTime(), diff = ms - t;
        switch (unit(u)) {
          case 'second': return Math.floor(diff / 1000);
          case 'minute': return Math.floor(diff / 60000);
          case 'hour': return Math.floor(diff / 3600000);
          case 'day': return Math.floor(diff / 86400000);
        }
        return diff;
      },
      startOf: function (u) {
        var x = new Date(ms);
        switch (unit(u == null ? 'day' : u)) {
          case 'year': x.setMonth(0, 1); x.setHours(0, 0, 0, 0); break;
          case 'month': x.setDate(1); x.setHours(0, 0, 0, 0); break;
          case 'day': x.setHours(0, 0, 0, 0); break;
          case 'hour': x.setMinutes(0, 0, 0); break;
          case 'minute': x.setSeconds(0, 0); break;
        }
        return dayjs(x.getTime());
      },
      endOf: function (u) {
        var x = new Date(ms);
        switch (unit(u == null ? 'day' : u)) {
          case 'year': x.setMonth(11, 31); x.setHours(23, 59, 59, 999); break;
          case 'month': x.setMonth(x.getMonth() + 1, 0); x.setHours(23, 59, 59, 999); break;
          case 'day': x.setHours(23, 59, 59, 999); break;
          case 'hour': x.setMinutes(59, 59, 999); break;
          case 'minute': x.setSeconds(59, 999); break;
        }
        return dayjs(x.getTime());
      },
      year: function () { return d.getFullYear(); },
      month: function () { return d.getMonth(); },
      date: function () { return d.getDate(); },
      hour: function () { return d.getHours(); },
      minute: function () { return d.getMinutes(); },
      second: function () { return d.getSeconds(); },
      day: function () { return d.getDay(); }
    };
  }
  dayjs.unix = function (sec) { return dayjs(Number(sec) * 1000); };
  dayjs.extend = function () { return dayjs; };
  dayjs.locale = function () { return dayjs; };
  dayjs.isDayjs = function (v) { return !!v && typeof v === 'object' && v._ms != null; };

  var DIGITS = '0123456789abcdefghijklmnopqrstuvwxyz';
  function radixParse(s, radix) {
    radix = radix == null ? 10 : Number(radix);
    s = String(s).trim();
    var neg = s.charAt(0) === '-';
    if (neg) s = s.slice(1);
    if (s.charAt(0) === '+') s = s.slice(1);
    if (radix === 16 && s.slice(0, 2).toLowerCase() === '0x') s = s.slice(2);
    var r = BigInt(radix), n = BigInt(0);
    for (var i = 0; i < s.length; i++) {
      var v = DIGITS.indexOf(s.charAt(i).toLowerCase());
      if (v < 0 || v >= radix) continue;
      n = n * r + BigInt(v);
    }
    return neg ? -n : n;
  }
  function toBig(x) {
    if (typeof x === 'bigint') return x;
    if (x && typeof x === 'object' && x._n != null) return x._n;
    if (typeof x === 'number') return BigInt(Math.trunc(x));
    return radixParse(x, 10);
  }
  function wrapBig(n) {
    var o = {
      _n: n,
      add: function (x) { return wrapBig(n + toBig(x)); },
      subtract: function (x) { return wrapBig(n - toBig(x)); },
      multiply: function (x) { return wrapBig(n * toBig(x)); },
      divide: function (x) { return wrapBig(n / toBig(x)); },
      mod: function (x) { var m = toBig(x); return wrapBig(((n % m) + m) % m); },
      pow: function (x) { return wrapBig(n ** toBig(x)); },
      modPow: function (e, m) {
        var r = BigInt(1), b = ((n % toBig(m)) + toBig(m)) % toBig(m), ex = toBig(e);
        while (ex > BigInt(0)) {
          if (ex & BigInt(1)) r = (r * b) % toBig(m);
          ex >>= BigInt(1);
          b = (b * b) % toBig(m);
        }
        return wrapBig(r);
      },
      compare: function (x) { var v = toBig(x); return n < v ? -1 : (n > v ? 1 : 0); },
      equals: function (x) { return n === toBig(x); },
      greater: function (x) { return n > toBig(x); },
      lesser: function (x) { return n < toBig(x); },
      isZero: function () { return n === BigInt(0); },
      toJSNumber: function () { return Number(n); },
      valueOf: function () { return Number(n); },
      toString: function (radix) { return n.toString(radix == null ? 10 : Number(radix)); }
    };
    o.plus = o.add; o.minus = o.subtract; o.times = o.multiply;
    o.compareTo = o.compare; o.eq = o.equals; o.gt = o.greater; o.lt = o.lesser;
    o.greaterOrEquals = function (x) { return n >= toBig(x); };
    o.geq = o.greaterOrEquals;
    o.lesserOrEquals = function (x) { return n <= toBig(x); };
    o.leq = o.lesserOrEquals;
    return o;
  }
  function bigInt(value, radix) {
    if (typeof value === 'bigint') return wrapBig(value);
    if (value && typeof value === 'object' && value._n != null) return wrapBig(value._n);
    if (typeof value === 'number') return wrapBig(BigInt(Math.trunc(value)));
    if (value == null) return wrapBig(BigInt(0));
    return wrapBig(radixParse(value, radix));
  }
  bigInt.zero = wrapBig(BigInt(0));
  bigInt.one = wrapBig(BigInt(1));
  bigInt.minusOne = wrapBig(BigInt(-1));
  bigInt.max = function (a, b) { return toBig(a) >= toBig(b) ? wrapBig(toBig(a)) : wrapBig(toBig(b)); };
  bigInt.min = function (a, b) { return toBig(a) <= toBig(b) ? wrapBig(toBig(a)) : wrapBig(toBig(b)); };

  /* ---------------- 模块表 ---------------- */
  var env = { getUserVariables: function () { return {}; }, capabilities: { structuredLyric: false }, version: '1.0.0' };
  var modules = {
    axios: axios, env: env, qs: qs, 'crypto-js': CryptoJS, crypto: CryptoJS,
    he: he, cheerio: cheerio, 'buffer': { Buffer: Buffer }, Buffer: { Buffer: Buffer },
    dayjs: dayjs,
    'big-integer': bigInt, bigint: bigInt, biginteger: bigInt
  };

  W.axios = axios;
  W.qs = qs;
  W.CryptoJS = CryptoJS;
  W.he = he;
  W.cheerio = cheerio;
  W.Buffer = Buffer;
  W.dayjs = dayjs;
  W.bigInt = bigInt;
  W.env = env;
  W.console = W.console || { log: function () { }, warn: function () { }, error: function () { } };
  W.require = function (name) {
    var key = String(name), hit = W['__mf' + key];
    if (hit) return hit;
    if (key === 'axios') return W.axios || axios;
    if (key === 'crypto-js' || key === 'crypto') return W.CryptoJS || CryptoJS;
    if (key === 'qs') return W.qs || qs;
    if (key === 'he') return W.he || he;
    if (key === 'cheerio') return W.cheerio || cheerio;
    if (key === 'dayjs') return W.dayjs || dayjs;
    if (key === 'buffer' || key === 'Buffer') return { Buffer: W.Buffer || Buffer };
    if (key === 'big-integer' || key === 'bigint' || key === 'biginteger') return W.bigInt || bigInt;
    if (key === 'env') return W.env || env;
    return modules[key] || {};
  };
  W.module = { exports: {} };
  W.exports = W.module.exports;
  W.global = W;
  W.globalThis = W;
})(window);
