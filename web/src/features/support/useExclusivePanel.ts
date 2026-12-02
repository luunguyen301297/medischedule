import { useEffect } from 'react'

const EVENT = 'ms-chat-panel-open'

/** Các khung chat nổi ở trang chủ (CSKH, trợ lý AI) chồng lên nhau: mở khung này thì khung kia tự thu lại. */
export function useExclusivePanel(name: string, open: boolean, close: () => void) {
  useEffect(() => {
    if (open) window.dispatchEvent(new CustomEvent(EVENT, { detail: name }))
  }, [open, name])
  useEffect(() => {
    const onOpen = (e: Event) => {
      if ((e as CustomEvent<string>).detail !== name) close()
    }
    window.addEventListener(EVENT, onOpen)
    return () => window.removeEventListener(EVENT, onOpen)
  }, [name])
}
