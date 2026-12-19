import { ShieldCheck } from 'lucide-react'

export function KioskHeader() {
  return <header className="kiosk-head">
    <span className="kiosk-brand"><ShieldCheck size={22}/> Cash → ZEC</span>
    <span className="kiosk-chip">testnet</span>
  </header>
}
