import { Client, type IMessage } from '@stomp/stompjs'
import { ref } from 'vue'

/** 后端推送的消息体：与 com.qingcang.wcs.realtime.RealtimeMessage 对齐 */
export interface RealtimeMessage {
  topic: string
  event: string
  key: string
  payload: unknown
  timestamp: number
}

type Handler = (msg: RealtimeMessage) => void

/**
 * 实时推送客户端（STOMP over WebSocket）。
 * <p>
 * 设计要点：
 * - 单例连接，多个页面各自 subscribe，断开自动重连
 * - 未登录不连；登录后由 AppLayout 触发 connect
 * - 连接失败不打扰用户（控制台留痕即可），页面仍可手动刷新
 */
const connected = ref(false)
const lastError = ref('')

let client: Client | null = null
const handlers = new Map<string, Set<Handler>>()

function wsUrl(): string {
  const proto = location.protocol === 'https:' ? 'wss:' : 'ws:'
  return `${proto}//${location.host}/ws`
}

/** 建立连接（幂等，已连接则忽略） */
export function connectRealtime() {
  if (client?.active) return
  client = new Client({
    brokerURL: wsUrl(),
    reconnectDelay: 5000,
    heartbeatIncoming: 0,
    heartbeatOutgoing: 0,
    debug: () => {
      /* 静默：避免控制台噪音 */
    },
    onConnect: () => {
      connected.value = true
      lastError.value = ''
      // 重新订阅已注册的主题
      handlers.forEach((_, topic) => doSubscribe(topic))
    },
    onDisconnect: () => {
      connected.value = false
    },
    onWebSocketClose: () => {
      connected.value = false
    },
    onStompError: (frame) => {
      lastError.value = frame.headers['message'] || 'STOMP 错误'
    }
  })
  client.activate()
}

/** 断开连接（退出登录时调用） */
export function disconnectRealtime() {
  if (client) {
    client.deactivate()
    client = null
  }
  connected.value = false
}

function doSubscribe(topic: string) {
  if (!client || !client.connected) return
  const dest = topic.startsWith('/topic/') ? topic : `/topic/${topic}`
  client.subscribe(dest, (frame: IMessage) => {
    const set = handlers.get(topic)
    if (!set?.size) return
    let msg: RealtimeMessage
    try {
      msg = JSON.parse(frame.body) as RealtimeMessage
    } catch {
      return
    }
    set.forEach((h) => {
      try {
        h(msg)
      } catch {
        /* 单个订阅者异常不影响其它 */
      }
    })
  })
}

/**
 * 订阅主题，返回取消函数。
 * 主题用短名即可：'robot' / 'task' / 'robot-task' / 'alert'
 */
export function subscribeRealtime(topic: string, handler: Handler): () => void {
  if (!handlers.has(topic)) {
    handlers.set(topic, new Set())
    doSubscribe(topic)
  }
  handlers.get(topic)!.add(handler)
  return () => {
    const set = handlers.get(topic)
    if (!set) return
    set.delete(handler)
    if (!set.size) handlers.delete(topic)
  }
}

export function useRealtimeStatus() {
  return { connected, lastError }
}
