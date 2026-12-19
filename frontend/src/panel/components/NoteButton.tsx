import { ArrowDown } from 'lucide-react'
import { format } from '../../shared/format'

type Props = { value: number, disabled: boolean, onClick: () => void }

export function NoteButton({ value, ...props }: Props) {
  return <button className="note" aria-label={`Вставить ${value} тенге`} {...props}>
    <svg viewBox="0 0 100 100" aria-hidden="true" className="engraving">
      {Array.from({length: 36}, (_, i) =>
        <ellipse key={i} cx="50" cy="50" rx="46" ry="23" transform={`rotate(${i * 5} 50 50)`} />
      )}
      <circle cx="50" cy="50" r="20" />
      <text x="50" y="59" textAnchor="middle">₸</text>
    </svg>
    <b>{format(value)} ₸</b>
    <span><ArrowDown size={15}/> Вставить</span>
  </button>
}
