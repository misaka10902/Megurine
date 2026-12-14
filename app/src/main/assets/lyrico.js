(function () {
  if (window.__lyricoPlatform) return;

  var HOST = window.LyricoHost;

  function bytesOf(value) {
    if (!value) return new Uint8Array(0);
    if (value instanceof Uint8Array) return value;
    if (value instanceof ArrayBuffer) return new Uint8Array(value);
    if (value.buffer instanceof ArrayBuffer && typeof value.length === "number") {
      return new Uint8Array(value.buffer, value.byteOffset || 0, value.length);
    }
    if (Array.isArray(value)) return new Uint8Array(value);
    return new Uint8Array(0);
  }

  function base64OfBytes(bytes) {
    var view = bytesOf(bytes);
    var binary = "";
    for (var i = 0; i < view.length; i++) binary += String.fromCharCode(view[i] & 0xff);
    return btoa(binary);
  }

  function bytesOfBase64(text) {
    var raw = atob(String(text == null ? "" : text).replace(/\s+/g, ""));
    var bytes = new Uint8Array(raw.length);
    for (var i = 0; i < raw.length; i++) bytes[i] = raw.charCodeAt(i);
    return bytes;
  }

  function encodeText(text) {
    return base64OfBytes(new TextEncoder().encode(String(text == null ? "" : text)));
  }

  function decodeText(base64) {
    try {
      return new TextDecoder("utf-8").decode(bytesOfBase64(base64));
    } catch (e) {
      return "";
    }
  }

  function urlToBase64(value) {
    var text = String(value == null ? "" : value).replace(/\s+/g, "").replace(/-/g, "+").replace(/_/g, "/");
    while (text.length % 4 !== 0) text += "=";
    return text;
  }

  function xorBytes(bytes, key) {
    var view = bytesOf(bytes);
    var mask = [];
    if (typeof key === "string") {
      for (var i = 0; i < key.length; i++) mask.push(key.charCodeAt(i) & 0xff);
    } else {
      mask = Array.from(key || []);
    }
    if (!mask.length) return view;
    var out = new Uint8Array(view.length);
    for (var j = 0; j < view.length; j++) out[j] = (view[j] ^ mask[j % mask.length]) & 0xff;
    return out;
  }

  function headerMap(raw) {
    var headers = {};
    var source = raw || {};
    for (var key in source) {
      if (!Object.prototype.hasOwnProperty.call(source, key)) continue;
      var value = source[key];
      headers[key] = Array.isArray(value) ? value.join(", ") : String(value == null ? "" : value);
    }
    return headers;
  }

  function qishuiSearch(target, options) {
    try {
      var query = {};
      var index = target.indexOf("?");
      if (index >= 0) {
        target.slice(index + 1).split("&").forEach(function (part) {
          if (!part) return;
          var eq = part.indexOf("=");
          var key = eq >= 0 ? part.slice(0, eq) : part;
          var value = eq >= 0 ? part.slice(eq + 1) : "";
          query[decodeURIComponent(key.replace(/\+/g, " "))] = decodeURIComponent(value.replace(/\+/g, " "));
        });
      }
      var keyword = String(query.q || "").trim();
      var cursor = Number(query.cursor || 0);
      var count = Number(query.count || 20);
      if (!(cursor >= 0)) cursor = 0;
      if (!(count > 0)) count = 20;
      var reqHeaders = {};
      var sourceHeaders = (options && options.headers) || {};
      for (var key in sourceHeaders) {
        if (Object.prototype.hasOwnProperty.call(sourceHeaders, key)) reqHeaders[key] = String(sourceHeaders[key]);
      }
      reqHeaders.Accept = "application/json";
      var publicUrl = "https://api-vehicle.volcengine.com/v2/search/type?keyword=" +
        encodeURIComponent(keyword) +
        "&search_type=music&limit=30&real_offset=0&search_source=qishui";
      var raw = HOST.request(JSON.stringify({
        method: "GET",
        url: publicUrl,
        headers: reqHeaders,
        contentType: "",
        body: "",
        bodyBase64: "",
        binary: false,
        connectTimeoutMs: 0,
        readTimeoutMs: 0
      }));
      var response = {};
      try { response = JSON.parse(raw || "{}") || {}; } catch (e) { response = {}; }
      var status = Number(response.code || 0);
      if (status < 200 || status >= 300) return null;
      var parsed = {};
      try { parsed = JSON.parse(response.body || "{}") || {}; } catch (e) { parsed = {}; }
      var list = parsed && parsed.data && Array.isArray(parsed.data.list) ? parsed.data.list : [];
      var items = [];
      var seen = {};
      for (var i = 0; i < list.length; i++) {
        var item = list[i];
        if (!item) continue;
        if (item.media_type && item.media_type !== "music") continue;
        var id = String(item.item_id || item.id || "");
        var name = String(item.title || item.name || "");
        if (!id || !name || seen[id]) continue;
        seen[id] = true;
        var author = item.author_info || item.author || {};
        var artistName = "";
        if (typeof author === "string") {
          artistName = author;
        } else {
          artistName = String(author.name || author.nickname || "");
        }
        if (!artistName && Array.isArray(item.authors)) {
          artistName = item.authors.map(function (a) { return (a && a.name) || ""; }).filter(Boolean).join("/");
        }
        var cover = String(item.cover_url || "");
        var albumName = String(item.collection_name || item.album_name || (item.album && item.album.name) || "");
        var duration = Number(item.duration || 0);
        if (duration > 0 && duration < 100000) duration = duration * 1000;
        items.push({
          entity: {
            track: {
              id: id,
              name: name,
              artists: artistName ? [{ name: artistName }] : [],
              album: {
                name: albumName,
                url_cover: cover ? { urls: [cover], uri: cover } : {}
              },
              duration: duration,
              publish_time: item.publish_time || item.create_time || "",
              tags: []
            }
          }
        });
      }
      var start = Math.min(cursor, items.length);
      var bodyText = JSON.stringify({
        status_code: 0,
        result_groups: [{ data: items.slice(start, start + count) }]
      });
      return { code: 200, message: "OK", headers: {}, body: bodyText, bodyBase64: "" };
    } catch (e) {
      return null;
    }
  }

  function performRequest(method, url, body, options, binary) {
    options = options || {};
    var targetUrl = String(url == null ? "" : url);
    if (method === "GET" && !binary && targetUrl.indexOf("https://api.qishui.com/luna/search/track") === 0) {
      var adapted = qishuiSearch(targetUrl, options);
      if (adapted) return adapted;
    }
    var payload = {
      method: method,
      url: String(url == null ? "" : url),
      headers: headerMap(options.headers),
      contentType: options.contentType ? String(options.contentType) : "",
      body: typeof body === "string" ? body : "",
      bodyBase64: "",
      binary: !!binary,
      connectTimeoutMs: Number(options.connectTimeoutMs || 0),
      readTimeoutMs: Number(options.readTimeoutMs || 0)
    };
    if (body != null && typeof body !== "string") payload.bodyBase64 = base64OfBytes(body);
    if (options.bodyBase64) payload.bodyBase64 = String(options.bodyBase64);

    var raw = HOST.request(JSON.stringify(payload));
    var parsed = {};
    try {
      parsed = JSON.parse(raw || "{}") || {};
    } catch (e) {
      parsed = {};
    }
    return {
      code: Number(parsed.code || 0),
      message: String(parsed.message || ""),
      headers: parsed.headers || {},
      body: String(parsed.body || ""),
      bodyBase64: String(parsed.bodyBase64 || "")
    };
  }

  function noopLog() {
    return "";
  }

  function makeCache(prefix) {
    var store = {};
    return {
      get: function (key) {
        var entry = store[prefix + String(key == null ? "" : key)];
        if (!entry) return "";
        if (entry.expiresAt > 0 && entry.expiresAt <= Date.now()) {
          delete store[prefix + String(key == null ? "" : key)];
          return "";
        }
        return entry.value;
      },
      set: function (key, value, ttlMs) {
        var ttl = Number(ttlMs || 0);
        store[prefix + String(key == null ? "" : key)] = {
          value: value == null ? "" : String(value),
          expiresAt: ttl > 0 ? Date.now() + ttl : 0
        };
        return "";
      },
      remove: function (key) {
        delete store[prefix + String(key == null ? "" : key)];
        return "";
      },
      clear: function () {
        store = {};
        return "";
      }
    };
  }

  function runtimeInfo() {
    try {
      return JSON.parse(HOST.runtimeInfo() || "{}") || {};
    } catch (e) {
      return {};
    }
  }

  window.__lyricoPlatform = function (pluginId, config) {
    var appInfo = {
      name: "Megurine",
      packageName: "moe.megurine.music",
      versionName: String(HOST.appVersion() || ""),
      versionCode: 0,
      buildType: "android",
      debug: false
    };
    var api = {
      log: {
        debug: noopLog,
        warn: noopLog,
        error: noopLog
      },
      i18n: {
        t: function (key) {
          return String(key == null ? "" : key);
        }
      },
      app: {
        getInfo: function () {
          return appInfo;
        },
        getUserAgent: function () {
          return String(HOST.userAgent() || "");
        }
      },
      runtime: {
        getInfo: function () {
          return runtimeInfo();
        }
      },
      cache: makeCache(String(pluginId || "") + "|"),
      crypto: {
        md5: function (text) {
          return String(HOST.md5(String(text == null ? "" : text)) || "");
        },
        aesEcbPkcs5EncryptBase64: function (text, key) {
          return String(HOST.aesEncrypt(String(text == null ? "" : text), String(key == null ? "" : key), false) || "");
        },
        aesEcbPkcs5EncryptHex: function (text, key) {
          return String(HOST.aesEncrypt(String(text == null ? "" : text), String(key == null ? "" : key), true) || "");
        },
        aesEcbPkcs5DecryptBase64ToText: function (base64, key) {
          return String(HOST.aesDecrypt(String(base64 == null ? "" : base64), String(key == null ? "" : key)) || "");
        }
      },
      base64: {
        encodeText: function (text) {
          return encodeText(text);
        },
        decodeText: function (base64) {
          return decodeText(base64);
        },
        encodeUrlText: function (text) {
          return encodeText(text).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
        },
        decodeUrlText: function (base64Url) {
          return decodeText(urlToBase64(base64Url));
        },
        dropBytes: function (base64, count) {
          var bytes = bytesOfBase64(base64);
          return base64OfBytes(bytes.subarray(Math.max(0, Number(count) || 0)));
        }
      },
      bytes: {
        xorBase64: function (base64, key) {
          return base64OfBytes(xorBytes(bytesOfBase64(base64), key));
        },
        xor: function (bytes, key) {
          return Array.from(xorBytes(bytes, key));
        }
      },
      compression: {
        inflateBytesToText: function (bytes) {
          return String(HOST.inflate(base64OfBytes(bytes)) || "");
        },
        inflateBase64ToText: function (base64) {
          return String(HOST.inflate(String(base64 == null ? "" : base64)) || "");
        }
      },
      http: {
        getText: function (url, options) {
          return performRequest("GET", url, null, options, false).body;
        },
        postText: function (url, body, options) {
          return performRequest("POST", url, body, options, false).body;
        },
        get: function (url, options) {
          return performRequest("GET", url, null, options, false);
        },
        post: function (url, body, options) {
          return performRequest("POST", url, body, options, false);
        },
        getBytes: function (url, options) {
          return performRequest("GET", url, null, options, true);
        },
        postBytesResponse: function (url, body, options) {
          return performRequest("POST", url, body, options, true);
        }
      }
    };
    api.config = config || {};
    return api;
  };
})();
