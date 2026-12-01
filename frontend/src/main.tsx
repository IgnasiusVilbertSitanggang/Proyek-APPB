import { startTransition, useEffect, useState, type ReactNode } from 'react'
import { createRoot } from 'react-dom/client'
import { BrowserRouter, Link, Navigate, NavLink, Route, Routes, useLocation, useNavigate } from 'react-router'
import { BellRing, LogOut, Menu, ShieldAlert, X } from 'lucide-react'
import { api, message, useData, type Account, type Announcement } from './api'
import { Card, Empty, Notice } from './components'
import { Announcements, Home, Lapor, Login, PublicReports } from './Public'
import { Detail } from './Detail'
import { AidPage, Dashboard, Logs, OperationalReports, Publish, Queue } from './Operations'
import { Categories, Historical, Imports, Operators } from './Admin'
import './style.css'

function Banner() {
  const { data } = useData<Announcement[]>('/pengumuman?label=Evakuasi', 0, 10000)
  if (!data?.[0]) return null
  return <div className="evacuation"><div className="container">
    <BellRing size={16} aria-hidden="true"/><span><strong>Evakuasi · {data[0].nama_kelurahan}</strong> — {data[0].judul}</span>
    <Link to="/pengumuman">Baca pengumuman</Link>
  </div></div>
}

function Header({ user, panel, logout }: { user: Account | null | undefined; panel: boolean; logout: () => void }) {
  const [menu, setMenu] = useState(false)
  const location = useLocation()
  useEffect(() => { setMenu(false) }, [location.pathname])
  return <header className="header">
    {!panel && <Banner/>}
    <div className="container nav-wrap">
      <Link to={panel ? '/panel' : '/'} className="brand">
        <span className="brand-icon"><ShieldAlert size={23}/></span><span><strong>APPB</strong><small>Pelaporan dan Penanganan Bencana</small></span>
      </Link>
      <button className="button outline menu-toggle" type="button" aria-expanded={menu} aria-label={menu ? 'Tutup menu' : 'Buka menu'}
        onClick={() => setMenu(value => !value)}>{menu ? <X size={20}/> : <Menu size={20}/>}</button>
      <nav className={`top-nav ${menu ? 'open' : ''}`} aria-label="Navigasi utama">
        <NavLink to="/" end>Beranda</NavLink>
        <NavLink to="/laporan">Laporan Publik</NavLink>
        <NavLink to="/pengumuman">Pengumuman</NavLink>
        {!panel && !user && <NavLink to="/lapor" className="button primary">Lapor Bencana</NavLink>}
        {user ? panel ? <button className="button outline small" type="button" onClick={logout}><LogOut size={16}/> Keluar</button>
          : <Link className="button outline small" to="/panel">Dashboard</Link>
          : <NavLink className="button outline small" to="/masuk">Masuk</NavLink>}
      </nav>
    </div>
  </header>
}

function PanelNav({ user }: { user: Account }) {
  return <aside className="sidebar">
    <div className="sidebar-account"><strong>{user.nama}</strong><small>{user.peran}{user.nama_kelurahan ? ` · ${user.nama_kelurahan}` : ''}</small></div>
    <nav aria-label="Menu dashboard">
      <NavLink to="/panel" end>Dashboard</NavLink>
      <NavLink to="/panel/laporan">{user.peran === 'Admin' ? 'Semua Laporan' : 'Laporan Wilayah'}</NavLink>
      {user.peran === 'Petugas' && <><NavLink to="/panel/verifikasi">Verifikasi</NavLink><NavLink to="/panel/pengumuman">Buat Pengumuman</NavLink></>}
      {user.peran !== 'Relawan' && <NavLink to="/panel/bantuan">Data Bantuan</NavLink>}
      {user.peran === 'Admin' && <>
        <NavLink to="/panel/akun/petugas">Kelola Petugas</NavLink>
        <NavLink to="/panel/akun/relawan">Kelola Relawan</NavLink>
        <NavLink to="/panel/kategori">Kategori Bencana</NavLink>
        <NavLink to="/panel/historis">Data Historis</NavLink>
        <NavLink to="/panel/impor">Impor Data</NavLink>
      </>}
      <NavLink to="/panel/log">Log Penanganan</NavLink>
    </nav>
  </aside>
}

function App() {
  const [user, setUser] = useState<Account | null>()
  const [error, setError] = useState('')
  const location = useLocation()
  const navigate = useNavigate()
  const panel = location.pathname.startsWith('/panel')
  async function reload() {
    const current = await api<Account | null>('/sesi')
    setUser(current)
    return current
  }
  useEffect(() => {
    reload().catch(error => { setError(message(error)); setUser(null) })
  }, [])
  useEffect(() => { window.scrollTo(0, 0) }, [location.pathname])
  function logout() {
    api('/keluar', 'POST').then(() => {
      startTransition(() => {
        setError('')
        setUser(null)
        navigate('/', { replace: true })
      })
    }).catch(error => setError(message(error)))
  }
  function allowed(peran: Account['peran'][], view: (account: Account) => ReactNode) {
    if (user === undefined) return <p className="muted" role="status">Memuat sesi…</p>
    if (!user) return <Navigate to="/masuk" replace/>
    if (!peran.includes(user.peran)) return <Notice>Akses ditolak untuk peran ini. <Link to="/panel">Kembali ke dashboard</Link></Notice>
    return view(user)
  }
  const all: Account['peran'][] = ['Admin','Petugas','Relawan']
  return <>
    <Header user={user} panel={panel} logout={logout}/>
    <div className={`container app-main ${panel && user ? 'panel' : ''}`}>
      {panel && user && <PanelNav user={user}/>}
      <main id="konten">
        {error && <Notice>{error}</Notice>}
        <Routes>
          <Route index element={<Home staff={Boolean(user)}/>}/>
          <Route path="/lapor" element={<Lapor/>}/>
          <Route path="/laporan" element={<PublicReports staff={Boolean(user)}/>}/>
          <Route path="/laporan/saya" element={user === undefined ? <p className="muted" role="status">Memuat sesi…</p>
            : user ? <Navigate to="/laporan" replace/> : <PublicReports own/>}/>
          <Route path="/laporan/:id" element={<Detail user={user || null}/>}/>
          <Route path="/pengumuman" element={<Announcements/>}/>
          <Route path="/masuk" element={<Login session={user || null} reload={async () => { const current = await reload(); setError(''); return current }}/>}/>
          <Route path="/panel" element={allowed(all, account => <Dashboard user={account}/>)}/>
          <Route path="/panel/laporan" element={allowed(all, account => <OperationalReports user={account}/>)}/>
          <Route path="/panel/laporan/:id" element={allowed(all, account => <Detail user={account} internal/>)}/>
          <Route path="/panel/verifikasi" element={allowed(['Petugas'], () => <Queue/>)}/>
          <Route path="/panel/pengumuman" element={allowed(['Petugas'], account => <Publish user={account}/>)}/>
          <Route path="/panel/bantuan" element={allowed(['Admin','Petugas'], account => <AidPage user={account}/>)}/>
          <Route path="/panel/log" element={allowed(all, () => <Logs/>)}/>
          <Route path="/panel/akun/:jenis" element={allowed(['Admin'], () => <Operators/>)}/>
          <Route path="/panel/kategori" element={allowed(['Admin'], () => <Categories/>)}/>
          <Route path="/panel/historis" element={allowed(['Admin'], () => <Historical/>)}/>
          <Route path="/panel/impor" element={allowed(['Admin'], () => <Imports/>)}/>
          <Route path="*" element={<Card><Empty text="Halaman tidak ditemukan."/><Link className="button outline" to="/">Kembali ke beranda</Link></Card>}/>
        </Routes>
      </main>
    </div>
    <footer><div className="container"><strong>APPB</strong><span>Aplikasi Pelaporan dan Penanganan Bencana</span></div></footer>
  </>
}

createRoot(document.getElementById('root')!).render(<BrowserRouter><App/></BrowserRouter>)
