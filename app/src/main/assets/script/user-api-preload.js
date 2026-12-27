/**
 * Qishui Watch — LX Music Custom Source v2.x Preload Bridge
 * 严格遵循落雪音乐自定义源协议（桌面版 + 移动版兼容）：
 * 挂载 globalThis.lx / window.lx，提供 EVENT_NAMES / on / send / request / utils / setTimeout / console
 */
;(function (global) {
  'use strict'

  if (typeof global.window === 'undefined') {
    global.window = global
  }
  if (typeof global.self === 'undefined') {
    global.self = global
  }

  const EVENT_NAMES = Object.freeze({
    request: 'request',
    inited: 'inited',
    updateAlert: 'updateAlert',
  })

  const eventHandlers = Object.create(null)
  const httpCallbacks = Object.create(null)
  const timerCallbacks = Object.create(null)
  let nextHttpId = 1
  let nextTimerId = 1

  function safeStringifyArg(arg) {
    if (arg === null) return 'null'
    if (arg === undefined) return 'undefined'
    if (typeof arg === 'string') return arg
    if (arg instanceof Error) return arg.stack || arg.message || String(arg)
    try {
      return JSON.stringify(arg)
    } catch (_) {
      return String(arg)
    }
  }

  global.console = {
    log: function () {
      const msg = Array.prototype.slice.call(arguments).map(safeStringifyArg).join(' ')
      if (typeof global.__lxNativeConsole === 'function') global.__lxNativeConsole('I', msg)
    },
    info: function () {
      const msg = Array.prototype.slice.call(arguments).map(safeStringifyArg).join(' ')
      if (typeof global.__lxNativeConsole === 'function') global.__lxNativeConsole('I', msg)
    },
    warn: function () {
      const msg = Array.prototype.slice.call(arguments).map(safeStringifyArg).join(' ')
      if (typeof global.__lxNativeConsole === 'function') global.__lxNativeConsole('W', msg)
    },
    error: function () {
      const msg = Array.prototype.slice.call(arguments).map(safeStringifyArg).join(' ')
      if (typeof global.__lxNativeConsole === 'function') global.__lxNativeConsole('E', msg)
    },
    debug: function () {
      const msg = Array.prototype.slice.call(arguments).map(safeStringifyArg).join(' ')
      if (typeof global.__lxNativeConsole === 'function') global.__lxNativeConsole('D', msg)
    },
  }

  // 轻量 Buffer 封装（内部用 base64 字符串与宿主零拷贝交换）
  function LxBuffer(b64) {
    this.__lxBuf = true
    this.__b64 = typeof b64 === 'string' ? b64 : ''
  }
  LxBuffer.prototype.toString = function (encoding) {
    const enc = encoding || 'utf8'
    return global.__lxNativeBufferToString(this.__b64, String(enc))
  }

  function toBase64Input(input, encoding) {
    if (input && input.__lxBuf) return input.__b64
    if (Array.isArray(input)) {
      return global.__lxNativeBytesJsonToB64(JSON.stringify(input))
    }
    if (input instanceof Uint8Array) {
      return global.__lxNativeBytesJsonToB64(JSON.stringify(Array.from(input)))
    }
    const str = input === null || input === undefined ? '' : String(input)
    return global.__lxNativeBufferFrom(str, String(encoding || 'utf8'))
  }

  // 提供基础 atob / btoa 兼容
  global.btoa = function (str) {
    return global.__lxNativeBufferFrom(String(str || ''), 'latin1')
  }
  global.atob = function (b64) {
    return global.__lxNativeBufferToString(String(b64 || ''), 'latin1')
  }

  // 定时器桥接（供脚本防抖/超时/重试使用）
  global.setTimeout = function (fn, delay) {
    if (typeof fn !== 'function') return 0
    const id = nextTimerId++
    const args = Array.prototype.slice.call(arguments, 2)
    timerCallbacks[id] = function () {
      fn.apply(null, args)
    }
    const ms = Math.max(0, Number(delay) || 0)
    global.__lxNativeSetTimeout(id, ms)
    return id
  }
  global.clearTimeout = function (id) {
    if (!id) return
    delete timerCallbacks[id]
    global.__lxNativeClearTimeout(Number(id) || 0)
  }

  global.__lxRunTimer = function (id) {
    const cb = timerCallbacks[id]
    delete timerCallbacks[id]
    if (typeof cb === 'function') {
      try {
        cb()
      } catch (e) {
        global.console.error('Timer error:', e)
      }
    }
  }

  // HTTP 回调回派
  global.__lxResolveHttp = function (reqId, errMsg, statusCode, headersJson, rawBody, isJsonHint) {
    const cb = httpCallbacks[reqId]
    delete httpCallbacks[reqId]
    if (typeof cb !== 'function') return
    if (errMsg) {
      try {
        cb(new Error(errMsg), null, null)
      } catch (e) {
        global.console.error('HTTP err callback failed:', e)
      }
      return
    }
    let headers = {}
    try {
      headers = headersJson ? JSON.parse(headersJson) : {}
    } catch (_) {}

    let parsedBody = rawBody
    if (typeof rawBody === 'string') {
      const trimmed = rawBody.trim()
      if (isJsonHint || (trimmed.startsWith('{') && trimmed.endsWith('}')) || (trimmed.startsWith('[') && trimmed.endsWith(']'))) {
        try {
          parsedBody = JSON.parse(rawBody)
        } catch (_) {
          parsedBody = rawBody
        }
      }
    }

    const resp = {
      statusCode: Number(statusCode) || 0,
      statusMessage: '',
      headers: headers,
      body: parsedBody,
      raw: rawBody,
    }
    try {
      cb(null, resp, parsedBody)
    } catch (e) {
      global.console.error('HTTP callback exception:', e)
    }
  }

  // 宿主向脚本发起 request 事件（musicUrl / lyric / pic）
  global.__lxDispatchRequest = function (callId, payloadJson) {
    const handler = eventHandlers[EVENT_NAMES.request]
    if (typeof handler !== 'function') {
      global.__lxNativeRequestResult(callId, false, '', '脚本未注册 request 事件处理函数')
      return
    }
    let payload
    try {
      payload = JSON.parse(payloadJson)
    } catch (e) {
      global.__lxNativeRequestResult(callId, false, '', '请求参数解析失败: ' + e)
      return
    }
    try {
      const result = handler(payload)
      Promise.resolve(result).then(
        function (data) {
          let serialized = ''
          if (typeof data === 'string') {
            serialized = JSON.stringify({ value: data })
          } else if (data && typeof data === 'object') {
            serialized = JSON.stringify({ value: data })
          } else {
            serialized = JSON.stringify({ value: data == null ? '' : String(data) })
          }
          global.__lxNativeRequestResult(callId, true, serialized, '')
        },
        function (err) {
          const msg = err && err.message ? err.message : String(err || '脚本返回失败')
          global.__lxNativeRequestResult(callId, false, '', msg)
        }
      )
    } catch (e) {
      const msg = e && e.message ? e.message : String(e)
      global.__lxNativeRequestResult(callId, false, '', msg)
    }
  }

  let scriptInfo = {
    name: '',
    description: '',
    version: '',
    author: '',
    homepage: '',
    rawScript: '',
  }
  try {
    if (typeof global.__lxInitScriptInfoJson === 'string' && global.__lxInitScriptInfoJson) {
      scriptInfo = JSON.parse(global.__lxInitScriptInfoJson)
    }
  } catch (_) {}

  const utils = {
    buffer: {
      from: function (input, encoding) {
        return new LxBuffer(toBase64Input(input, encoding || 'utf8'))
      },
      bufToString: function (buf, format) {
        const b64 = toBase64Input(buf, 'utf8')
        return global.__lxNativeBufferToString(b64, String(format || 'utf8'))
      },
    },
    crypto: {
      md5: function (str) {
        return global.__lxNativeMd5(String(str == null ? '' : str))
      },
      randomBytes: function (size) {
        const b64 = global.__lxNativeRandomBytes(Number(size) || 16)
        return new LxBuffer(b64)
      },
      aesEncrypt: function (buffer, mode, key, iv) {
        const dataB64 = toBase64Input(buffer, 'utf8')
        const keyB64 = toBase64Input(key, 'utf8')
        const ivB64 = iv ? toBase64Input(iv, 'utf8') : ''
        const resB64 = global.__lxNativeAesEncrypt(dataB64, String(mode || 'aes-128-cbc'), keyB64, ivB64)
        return new LxBuffer(resB64)
      },
      rsaEncrypt: function (buffer, key) {
        const dataB64 = toBase64Input(buffer, 'utf8')
        const resB64 = global.__lxNativeRsaEncrypt(dataB64, String(key || ''))
        return new LxBuffer(resB64)
      },
    },
    zlib: {
      inflate: function (buffer) {
        return new Promise(function (resolve, reject) {
          try {
            const b64 = toBase64Input(buffer, 'utf8')
            const outB64 = global.__lxNativeZlibInflate(b64)
            resolve(new LxBuffer(outB64))
          } catch (e) {
            reject(e)
          }
        })
      },
      deflate: function (buffer) {
        return new Promise(function (resolve, reject) {
          try {
            const b64 = toBase64Input(buffer, 'utf8')
            const outB64 = global.__lxNativeZlibDeflate(b64)
            resolve(new LxBuffer(outB64))
          } catch (e) {
            reject(e)
          }
        })
      },
    },
  }

  global.lx = {
    EVENT_NAMES: EVENT_NAMES,
    version: '2.0.0',
    env: 'mobile',
    currentScriptInfo: scriptInfo,
    utils: utils,
    on: function (eventName, handler) {
      if (typeof handler !== 'function') {
        throw new Error('lx.on handler must be a function')
      }
      eventHandlers[String(eventName)] = handler
    },
    send: function (eventName, data) {
      const name = String(eventName)
      let payloadJson = '{}'
      try {
        payloadJson = JSON.stringify(data == null ? {} : data)
      } catch (_) {}
      global.__lxNativeSend(name, payloadJson)
      return Promise.resolve()
    },
    request: function (url, options, callback) {
      let opts = options
      let cb = callback
      if (typeof options === 'function') {
        cb = options
        opts = {}
      }
      opts = opts || {}
      const reqId = nextHttpId++
      if (typeof cb === 'function') {
        httpCallbacks[reqId] = cb
      }
      let optsJson = '{}'
      try {
        optsJson = JSON.stringify({
          method: opts.method || 'GET',
          headers: opts.headers || {},
          body: opts.body === undefined ? null : opts.body,
          form: opts.form === undefined ? null : opts.form,
          formData: opts.formData === undefined ? null : opts.formData,
          timeout: Number(opts.timeout) || 8000,
        })
      } catch (_) {}
      global.__lxNativeHttpRequest(reqId, String(url || ''), optsJson)
      return function cancelRequest() {
        delete httpCallbacks[reqId]
        global.__lxNativeCancelHttp(reqId)
      }
    },
  }
})(globalThis)
