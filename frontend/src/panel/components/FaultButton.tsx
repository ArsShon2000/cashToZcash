import { Ban, TriangleAlert } from 'lucide-react'

type Props = { fault: 'fake' | 'jam', disabled: boolean, onClick: () => void }

export function FaultButton({ fault, ...props }: Props) {
  const Icon = fault === 'jam' ? TriangleAlert : Ban
  return <button {...props}>
    <Icon size={18} />{fault === 'jam' ? 'Замятие' : 'Фальшивка'}
  </button>
}
