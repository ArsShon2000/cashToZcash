import { createRoot } from 'react-dom/client'
import { BrowserRouter, Navigate, Route, Routes } from 'react-router-dom'
import { PanelApp } from './panel/PanelApp'
import { AdminApp } from './admin/AdminApp'
import { Hardware } from './admin/Hardware'
import { local } from './shared/format'

const path = location.pathname.replace(/\/$/, '')
const title = path === '/admin' ? 'Управление приёмом' :
  path === '/hardware' ? 'Архитектура CIM' : 'Пульт купюроприёмника'
document.title = 'Cash → ZEC · ' + title
if (path === '/admin') window.name = 'cim-admin'
if (path === '/panel') window.name = 'cim-panel'

createRoot(document.getElementById('root')!).render(
  <BrowserRouter>
    <Routes>
      <Route path="/panel" element={<PanelApp />} />
      <Route path="/hardware" element={<Hardware />} />
      {local && <Route path="/admin" element={<AdminApp />} />}
      {/* The kiosk team owns /. Keep demo routes independent of its implementation. */}
      <Route path="/" element={<a href="/panel">Открыть пульт купюроприёмника</a>} />
      <Route path="*" element={<Navigate replace to="/panel" />} />
    </Routes>
  </BrowserRouter>
)
