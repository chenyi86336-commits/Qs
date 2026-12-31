'use strict'

globalThis.lx_setup = (key, id, name, description, version, author, homepage, rawScript) => {
  delete globalThis.lx_setup
  const _nativeCall = globalThis.__lx_native_call__
  delete globalThis.__lx_native_call__

  const checkLength = (str, length = 1048576) => {
    if (typeof str === 'string' && str.length > length) throw new Error('Input too long')
    return str
  }

  const nativeFuncNames = [
    '__lx_native_call__set_timeout',
    '__lx_native_call__utils_str2b64',
    '__lx_native_call__utils_buf2b64',
    '__lx_native_call__utils_b642buf',
    '__lx_native_call__utils_str2md5',
    '__lx_native_call__utils_aes_encrypt',
    '__lx_native_call__utils_rsa_encrypt',
    '__lx_native_call__utils_zlib_inflate',
    '__lx_native_call__utils_zlib_deflate',
  ]
  const nativeFuncs = {}
  for (const fnName of nativeFuncNames) {
    const nativeFunc = globalThis[fnName]
    delete globalThis[fnName]
    nativeFuncs[fnName.replace('__lx_native_call__', '')] = (...args) => {
      for (const arg of args) checkLength(arg)
      return nativeFunc(...args)
    }
  }

  const KEY_PREFIX = {
    publicKeyStart: '-----BEGIN PUBLIC KEY-----',
    publicKeyEnd: '-----END PUBLIC KEY-----',
    privateKeyStart: '-----BEGIN PRIVATE KEY-----',
    privateKeyEnd: '-----END PRIVATE KEY-----',
  }
  const RSA_PADDING = {
    OAEPWithSHA1AndMGF1Padding: 'RSA/ECB/OAEPWithSHA1AndMGF1Padding',
    NoPadding: 'RSA/ECB/NoPadding',
  }
  const AES_MODE = {
    CBC_128_PKCS7Padding: 'AES/CBC/PKCS7Padding',
    ECB_128_NoPadding: 'AES',
  }

  const nativeCall = (action, data) => {
    const serialized = JSON.stringify(data)
    checkLength(serialized, 2097152)
    _nativeCall(key, action, serialized)
  }

  const callbacks = new Map()
  let timeoutId = 0
  const _setTimeout = (callback, timeout = 0, ...params) => {
    if (typeof callback !== 'function') throw new Error('callback required a function')
    const ms = Number(timeout) || 0
    if (ms < 0) throw new Error('timeout required a non-negative number')
    if (timeoutId > 90000000000) throw new Error('max timeout')
    const tid = timeoutId++
    callbacks.set(tid, {
      callback(...args) {
        callback(...args)
      },
      params,
    })
    nativeFuncs.set_timeout(tid, parseInt(ms, 10))
    return tid
  }
  const _clearTimeout = (tid) => {
    if (callbacks.has(tid)) callbacks.delete(tid)
  }
  const handleSetTimeout = (tid) => {
    const target = callbacks.get(tid)
    if (!target) return
    callbacks.delete(tid)
    target.callback(...target.params)
  }

  function bytesToString(bytes) {
    let result = ''
    let i = 0
    while (i < bytes.length) {
      const b0 = bytes[i]
      if (b0 < 128) {
        result += String.fromCharCode(b0)
        i++
      } else if (b0 >= 192 && b0 < 224 && i + 1 < bytes.length) {
        result += String.fromCharCode(((b0 & 31) << 6) | (bytes[i + 1] & 63))
        i += 2
      } else if (i + 2 < bytes.length) {
        result += String.fromCharCode(((b0 & 15) << 12) | ((bytes[i + 1] & 63) << 6) | (bytes[i + 2] & 63))
        i += 3
      } else {
        i++
      }
    }
    return result
  }

  function stringToBytes(inputString) {
    const bytes = []
    for (let i = 0; i < inputString.length; i++) {
      const charCode = inputString.charCodeAt(i)
      if (charCode < 128) {
        bytes.push(charCode)
      } else if (charCode < 2048) {
        bytes.push((charCode >> 6) | 192)
        bytes.push((charCode & 63) | 128)
      } else {
        bytes.push((charCode >> 12) | 224)
        bytes.push(((charCode >> 6) & 63) | 128)
        bytes.push((charCode & 63) | 128)
      }
    }
    return bytes
  }

  const NATIVE_EVENTS_NAMES = {
    init: 'init',
    showUpdateAlert: 'showUpdateAlert',
    request: 'request',
    cancelRequest: 'cancelRequest',
    response: 'response',
  }
  const EVENT_NAMES = {
    request: 'request',
    inited: 'inited',
    updateAlert: 'updateAlert',
  }
  const eventNames = Object.values(EVENT_NAMES)
  const events = {
    request: null,
  }
  const allSources = ['kw', 'kg', 'tx', 'wy', 'mg', 'local']
  const supportQualitys = {
    kw: ['128k', '320k', 'flac', 'flac24bit'],
    kg: ['128k', '320k', 'flac', 'flac24bit'],
    tx: ['128k', '320k', 'flac', 'flac24bit'],
    wy: ['128k', '320k', 'flac', 'flac24bit'],
    mg: ['128k', '320k', 'flac', 'flac24bit'],
    local: [],
  }
  const supportActions = {
    kw: ['musicUrl', 'lyric', 'pic'],
    kg: ['musicUrl', 'lyric', 'pic'],
    tx: ['musicUrl', 'lyric', 'pic'],
    wy: ['musicUrl', 'lyric', 'pic'],
    mg: ['musicUrl', 'lyric', 'pic'],
    local: ['musicUrl', 'lyric', 'pic'],
  }

  const verifyLyricInfo = (info) => {
    if (typeof info !== 'object' || info == null || typeof info.lyric !== 'string') throw new Error('failed')
    if (info.lyric.length > 51200) throw new Error('failed')
    return {
      lyric: info.lyric,
      tlyric: typeof info.tlyric === 'string' && info.tlyric.length < 51200 ? info.tlyric : null,
      rlyric: typeof info.rlyric === 'string' && info.rlyric.length < 51200 ? info.rlyric : null,
      lxlyric: typeof info.lxlyric === 'string' && info.lxlyric.length < 81920 ? info.lxlyric : null,
    }
  }

  const requestQueue = new Map()
  let isInitedApi = false
  let isShowedUpdateAlert = false

  const sendNativeRequest = (url, options, callback) => {
    const requestKey = Math.random().toString()
    const requestInfo = {
      aborted: false,
      abort: () => {
        requestInfo.aborted = true
        nativeCall(NATIVE_EVENTS_NAMES.cancelRequest, requestKey)
      },
    }
    requestQueue.set(requestKey, {
      callback,
      requestInfo,
    })
    nativeCall(NATIVE_EVENTS_NAMES.request, { requestKey, url, options })
    return requestInfo
  }

  const handleNativeResponse = ({ requestKey, error, response }) => {
    const targetRequest = requestQueue.get(requestKey)
    if (!targetRequest) return
    requestQueue.delete(requestKey)
    targetRequest.requestInfo.aborted = true
    if (error == null) targetRequest.callback(null, response)
    else targetRequest.callback(new Error(error), null)
  }

  const handleRequest = ({ requestKey, data }) => {
    if (!events.request) {
      return nativeCall(NATIVE_EVENTS_NAMES.response, {
        requestKey,
        status: false,
        errorMessage: 'Request event is not defined',
      })
    }
    try {
      Promise.resolve(
        events.request.call(globalThis.lx, {
          source: data.source,
          action: data.action,
          info: data.info,
        })
      ).then((response) => {
        let result
        switch (data.action) {
          case 'musicUrl': {
            const resolvedUrl = typeof response === 'string'
              ? response.trim()
              : (response && typeof response === 'object' && typeof response.url === 'string' ? response.url.trim() : '')
            if (!resolvedUrl || resolvedUrl.length > 4096 || !/^https?:/.test(resolvedUrl)) {
              throw new Error('脚本返回无效音频链接')
            }
            result = {
              source: data.source,
              action: data.action,
              data: {
                type: data.info.type,
                url: resolvedUrl,
              },
            }
            break
          }
          case 'lyric':
            result = {
              source: data.source,
              action: data.action,
              data: verifyLyricInfo(response),
            }
            break
          case 'pic':
            if (typeof response !== 'string' || response.length > 2048 || !/^https?:/.test(response)) {
              throw new Error('failed')
            }
            result = {
              source: data.source,
              action: data.action,
              data: response,
            }
            break
          default:
            result = {
              source: data.source,
              action: data.action,
              data: response,
            }
            break
        }
        nativeCall(NATIVE_EVENTS_NAMES.response, { requestKey, status: true, result })
      }).catch((err) => {
        nativeCall(NATIVE_EVENTS_NAMES.response, {
          requestKey,
          status: false,
          errorMessage: err && err.message ? err.message : String(err || 'request rejected'),
        })
      })
    } catch (err) {
      nativeCall(NATIVE_EVENTS_NAMES.response, {
        requestKey,
        status: false,
        errorMessage: err && err.message ? err.message : String(err || 'request threw'),
      })
    }
  }

  const jsCall = (action, data) => {
    switch (action) {
      case '__run_error__':
        if (!isInitedApi) isInitedApi = true
        return
      case '__set_timeout__':
        handleSetTimeout(data)
        return
      case 'request':
        handleRequest(data)
        return
      case 'response':
        handleNativeResponse(data)
        return
    }
    return 'Unknown action: ' + action
  }

  Object.defineProperty(globalThis, '__lx_native__', {
    enumerable: false,
    configurable: false,
    writable: false,
    value: (_key, action, data) => {
      if (key !== _key) return 'Invalid key'
      return data == null ? jsCall(action) : jsCall(action, JSON.parse(data))
    },
  })

  const handleInit = (info) => {
    if (!info) {
      nativeCall(NATIVE_EVENTS_NAMES.init, {
        info: null,
        status: false,
        errorMessage: 'Missing required parameter init info',
      })
      return
    }
    const sourceInfo = { sources: {} }
    try {
      const rawSources = info.sources || {}
      for (const source of allSources) {
        const userSource = rawSources[source]
        if (!userSource) continue
        if (userSource.type && userSource.type !== 'music') continue
        const qualitys = supportQualitys[source] || []
        const actions = supportActions[source] || ['musicUrl']
        const userActions = Array.isArray(userSource.actions) ? userSource.actions : ['musicUrl']
        const userQualitys = Array.isArray(userSource.qualitys)
          ? userSource.qualitys
          : (Array.isArray(userSource.qualities) ? userSource.qualities : [])
        sourceInfo.sources[source] = {
          name: userSource.name || source,
          type: 'music',
          actions: actions.filter((a) => userActions.includes(a)),
          qualitys: qualitys.filter((q) => userQualitys.includes(q)),
        }
      }
    } catch (error) {
      nativeCall(NATIVE_EVENTS_NAMES.init, {
        info: null,
        status: false,
        errorMessage: error && error.message ? error.message : String(error),
      })
      return
    }
    nativeCall(NATIVE_EVENTS_NAMES.init, { info: sourceInfo, status: true })
  }

  const handleShowUpdateAlert = (data, resolve, reject) => {
    if (!data || typeof data !== 'object') return reject(new Error('parameter format error.'))
    if (!data.log || typeof data.log !== 'string') return reject(new Error('log is required.'))
    if (data.updateUrl && !/^https?:\/\/[^\s$.?#].[^\s]*$/.test(data.updateUrl) && data.updateUrl.length > 1024) {
      delete data.updateUrl
    }
    if (data.log.length > 1024) data.log = data.log.substring(0, 1024) + '...'
    nativeCall(NATIVE_EVENTS_NAMES.showUpdateAlert, { log: data.log, updateUrl: data.updateUrl, name })
    resolve()
  }

  const dataToB64 = (data) => {
    if (typeof data === 'string') return nativeFuncs.utils_str2b64(data)
    if (Array.isArray(data) || ArrayBuffer.isView(data)) {
      const bytes = Array.from(new Uint8Array(data.buffer || data, data.byteOffset || 0, data.byteLength != null ? data.byteLength : data.length))
      return nativeFuncs.utils_buf2b64(JSON.stringify(bytes))
    }
    throw new Error('data type error: ' + typeof data)
  }

  const utils = {
    crypto: {
      aesEncrypt(buffer, mode, keyBuf, ivBuf) {
        switch (mode) {
          case 'aes-128-cbc':
            return utils.buffer.from(
              nativeFuncs.utils_aes_encrypt(dataToB64(buffer), dataToB64(keyBuf), dataToB64(ivBuf), AES_MODE.CBC_128_PKCS7Padding),
              'base64'
            )
          case 'aes-128-ecb':
            return utils.buffer.from(
              nativeFuncs.utils_aes_encrypt(dataToB64(buffer), dataToB64(keyBuf), '', AES_MODE.ECB_128_NoPadding),
              'base64'
            )
          default:
            throw new Error('Unsupported AES mode: ' + mode)
        }
      },
      rsaEncrypt(buffer, pubKey) {
        if (typeof pubKey !== 'string') throw new Error('Invalid RSA key')
        const cleanKey = pubKey
          .replace(KEY_PREFIX.publicKeyStart, '')
          .replace(KEY_PREFIX.publicKeyEnd, '')
        return utils.buffer.from(
          nativeFuncs.utils_rsa_encrypt(dataToB64(buffer), cleanKey, RSA_PADDING.NoPadding),
          'base64'
        )
      },
      randomBytes(size) {
        const n = Math.max(0, Number(size) || 0)
        const byteArray = new Uint8Array(n)
        for (let i = 0; i < n; i++) {
          byteArray[i] = Math.floor(Math.random() * 256)
        }
        return byteArray
      },
      md5(str) {
        if (typeof str !== 'string') throw new Error('param required a string')
        return nativeFuncs.utils_str2md5(encodeURIComponent(str))
      },
    },
    buffer: {
      from(input, encoding) {
        if (typeof input === 'string') {
          switch (encoding) {
            case 'binary':
            case 'latin1': {
              const arr = new Uint8Array(input.length)
              for (let i = 0; i < input.length; i++) arr[i] = input.charCodeAt(i) & 0xff
              return arr
            }
            case 'base64': {
              const jsonArr = nativeFuncs.utils_b642buf(input)
              return new Uint8Array(jsonArr ? JSON.parse(jsonArr) : [])
            }
            case 'hex': {
              const clean = input.replace(/\s+/g, '')
              const matched = clean.match(/.{1,2}/g)
              return new Uint8Array(matched ? matched.map((b) => parseInt(b, 16)) : [])
            }
            default:
              return new Uint8Array(stringToBytes(input))
          }
        } else if (Array.isArray(input) || ArrayBuffer.isView(input)) {
          return new Uint8Array(input)
        } else {
          throw new Error('Unsupported input type: ' + typeof input)
        }
      },
      bufToString(buf, format) {
        if (Array.isArray(buf) || ArrayBuffer.isView(buf)) {
          const u8 = new Uint8Array(buf.buffer || buf, buf.byteOffset || 0, buf.byteLength != null ? buf.byteLength : buf.length)
          switch (format) {
            case 'binary':
              return u8
            case 'hex':
              return u8.reduce((str, byte) => str + byte.toString(16).padStart(2, '0'), '')
            case 'base64':
              return nativeFuncs.utils_buf2b64(JSON.stringify(Array.from(u8)))
            case 'utf8':
            case 'utf-8':
            default:
              return bytesToString(Array.from(u8))
          }
        } else {
          throw new Error('Input is not a valid buffer')
        }
      },
    },
    zlib: {
      inflate(buf) {
        return new Promise((resolve, reject) => {
          try {
            const b64 = nativeFuncs.utils_zlib_inflate(dataToB64(buf))
            resolve(utils.buffer.from(b64, 'base64'))
          } catch (e) {
            reject(e)
          }
        })
      },
      deflate(buf) {
        return new Promise((resolve, reject) => {
          try {
            const b64 = nativeFuncs.utils_zlib_deflate(dataToB64(buf))
            resolve(utils.buffer.from(b64, 'base64'))
          } catch (e) {
            reject(e)
          }
        })
      },
    },
  }

  globalThis.lx = {
    EVENT_NAMES,
    request(url, optionsOrCallback, maybeCallback) {
      let rawOpts = optionsOrCallback
      let cb = maybeCallback
      if (typeof optionsOrCallback === 'function') {
        cb = optionsOrCallback
        rawOpts = {}
      }
      const { method = 'get', timeout, headers, body, form, formData, binary } = rawOpts || {}
      const options = { headers: headers || {}, binary: binary === true }
      if (timeout && typeof timeout === 'number' && timeout > 0) {
        options.timeout = Math.min(timeout, 60000)
      }
      let req = sendNativeRequest(url, { method, body, form, formData, ...options }, (err, resp) => {
        if (typeof cb !== 'function') return
        if (err) {
          cb(err, null, null)
        } else {
          cb(
            null,
            {
              statusCode: resp.statusCode,
              statusMessage: resp.statusMessage || '',
              headers: resp.headers || {},
              body: resp.body,
            },
            resp.body
          )
        }
      })
      return () => {
        if (req && !req.aborted) req.abort()
        req = null
      }
    },
    send(eventName, data) {
      return new Promise((resolve, reject) => {
        if (!eventNames.includes(eventName)) return reject(new Error('The event is not supported: ' + eventName))
        switch (eventName) {
          case EVENT_NAMES.inited:
            if (isInitedApi) return reject(new Error('Script is inited'))
            isInitedApi = true
            handleInit(data)
            resolve()
            break
          case EVENT_NAMES.updateAlert:
            if (isShowedUpdateAlert) return reject(new Error('The update alert can only be called once.'))
            isShowedUpdateAlert = true
            handleShowUpdateAlert(data, resolve, reject)
            break
          default:
            reject(new Error('Unknown event name: ' + eventName))
        }
      })
    },
    on(eventName, handler) {
      if (!eventNames.includes(eventName)) return Promise.reject(new Error('The event is not supported: ' + eventName))
      switch (eventName) {
        case EVENT_NAMES.request:
          events.request = handler
          break
        default:
          return Promise.reject(new Error('The event is not supported: ' + eventName))
      }
      return Promise.resolve()
    },
    utils,
    currentScriptInfo: {
      name,
      description,
      version,
      author,
      homepage,
      rawScript,
    },
    version: '2.0.0',
    env: 'mobile',
  }

  globalThis.setTimeout = _setTimeout
  globalThis.clearTimeout = _clearTimeout
  if (typeof globalThis.window === 'undefined') globalThis.window = globalThis
  if (typeof globalThis.self === 'undefined') globalThis.self = globalThis

  const freezeObject = (obj) => {
    if (typeof obj !== 'object' || obj == null) return
    Object.freeze(obj)
    for (const subObj of Object.values(obj)) freezeObject(subObj)
  }
  freezeObject(globalThis.lx)

  console.log('Preload finished.')
}
