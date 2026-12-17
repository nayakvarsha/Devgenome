import { useEffect, useRef, useState } from 'react'
import SockJS from 'sockjs-client'
import { Client } from '@stomp/stompjs'

/**
 * Subscribes to /topic/analysis/{userId} — the STOMP channel the backend's
 * AnalysisOrchestrationService pushes status strings to during a scan
 * ("Cloning repository...", "Analyzing commit history...", etc).
 */
export function useAnalysisProgress(userId) {
  const [messages, setMessages] = useState([])
  const [connected, setConnected] = useState(false)
  const clientRef = useRef(null)

  useEffect(() => {
    if (!userId) return

    const client = new Client({
      webSocketFactory: () => new SockJS('/ws'),
      reconnectDelay: 3000,
      onConnect: () => {
        setConnected(true)
        client.subscribe(`/topic/analysis/${userId}`, (frame) => {
          setMessages((prev) => [...prev, frame.body])
        })
      },
      onDisconnect: () => setConnected(false),
    })

    client.activate()
    clientRef.current = client

    return () => {
      client.deactivate()
    }
  }, [userId])

  const clear = () => setMessages([])

  return { messages, connected, clear }
}
