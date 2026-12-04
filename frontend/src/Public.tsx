import { useState, type FormEvent } from 'react'
import { ArrowRight, Bell, ClipboardList, FilePlus2, Phone, ShieldCheck } from 'lucide-react'
import { Link, useNavigate } from 'react-router'
import {
  api, EMPTY_REGION, formatDate, LABEL, query, ticket, useAction, useData,
  type Account, type Announcement, type Summary,
} from './api'
import { ActionNotice, Card, CategoryField, Empty, Field, Load, Page, RegionFields, ReportList, Tag, toForm } from './components'

export function AnnouncementCard({ row }: { row: Announcement }) {
  return <article className="announcement">
    <div className="announcement-head"><Tag text={row.label}/><small>{formatDate(row.waktu_diumumkan)}</small></div>
    <h3>{row.judul}</h3>
    <p className="muted">{row.nama_bencana} · {row.nama_kelurahan}, {row.nama_kota}</p>
    <p className="multiline">{row.deskripsi}</p>
    {row.id_laporan && <Link className="text-link" to={`/laporan/${row.id_laporan}`}>Lihat {ticket(row.id_laporan)} <ArrowRight size={15}/></Link>}
  </article>
}

export function Home({ staff = false }: { staff?: boolean }) {
  const summary = useData<Summary>('/ringkasan', 0, 10000)
  const announcements = useData<Announcement[]>('/pengumuman', 0, 10000)
  return <div className="stack home">
    {!staff && <section className="hero">
      <div><h1>Laporkan bencana di sekitar Anda</h1>
        <p>Sampaikan lokasi dan kondisi kejadian untuk diperiksa Petugas. Pantau laporan resmi dan pengumuman di wilayahmu.</p>
        <div className="actions"><Link className="button white" to="/lapor"><FilePlus2 size={20}/> Lapor Bencana</Link>
          <Link className="button hero-outline" to="/laporan"><ClipboardList size={19}/> Laporan Publik</Link></div>
      </div>
      <div className="hero-aside"><ShieldCheck size={35}/><strong>Lapor sebagai warga</strong><span>Isi laporan tanpa akun. Simpan nomor tiket untuk mengenali laporanmu.</span></div>
    </section>}
    <div className="emergency"><Phone size={19}/> <span>Untuk keadaan darurat, hubungi layanan darurat setempat terlebih dahulu.</span></div>
    <Load busy={summary.busy} error={summary.error}/>
    {summary.data && <div className="metrics">
      <Link className="metric" to="/laporan"><span>Laporan resmi</span><strong>{summary.data.resmi}</strong><ArrowRight size={17}/></Link>
      <Link className="metric" to="/laporan?status=Sedang+Ditangani"><span>Sedang ditangani</span><strong>{summary.data.sedang}</strong><ArrowRight size={17}/></Link>
      <Link className="metric" to="/laporan?status=Case+Closed"><span>Kasus ditutup</span><strong>{summary.data.tutup}</strong><ArrowRight size={17}/></Link>
    </div>}
    <section><div className="section-head"><h2><Bell size={20}/> Pengumuman terbaru</h2><Link to="/pengumuman" className="text-link">Semua pengumuman <ArrowRight size={16}/></Link></div>
      <Load busy={announcements.busy} error={announcements.error}/>
      {announcements.data && (announcements.data.length ? <div className="announcements">{announcements.data.slice(0, 3).map(row =>
        <AnnouncementCard key={row.id_pengumuman} row={row}/>)}</div> : <Card><Empty text="Belum ada pengumuman."/></Card>)}
    </section>
  </div>
}

export function Lapor() {
  const [region, setRegion] = useState(EMPTY_REGION)
  const action = useAction()
  const navigate = useNavigate()
  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const form = toForm(event)
    form.set('id_kelurahan', region.kelurahan)
    const files = form.getAll('foto').filter(item => item instanceof File && item.size)
    form.delete('foto')
    files.forEach(file => form.append('foto', file))
    void action.run(async () => {
      if (!region.kelurahan) throw new Error('Pilih wilayah sampai kelurahan/desa.')
      if (files.length > 5) throw new Error('Pilih paling banyak 5 foto.')
      const result = await api<{ id_laporan: string }>('/laporan', 'POST', form)
      navigate(`/laporan/${result.id_laporan}?terkirim=1`)
    })
  }
  return <Page title="Lapor Bencana" description="Isi kejadian yang kamu lihat. Laporan masuk ke antrean verifikasi sesuai kelurahan.">
    <Card className="form-card"><form className="stack" onSubmit={submit}>
      <Field label="Judul laporan"><input name="judul_laporan" required maxLength={180} placeholder="Contoh: Banjir di Jalan Mawar"/></Field>
      <CategoryField/>
      <RegionFields selection={region} onChange={setRegion} required/>
      <Field label="Alamat kejadian"><input name="alamat" required minLength={10} maxLength={255} placeholder="Nama jalan, RT/RW, atau patokan"/></Field>
      <Field label="Deskripsi kejadian"><textarea name="deskripsi" rows={5} required minLength={20} maxLength={10000} placeholder="Jelaskan apa yang terjadi dan kondisi di lokasi."/></Field>
      <div className="fields"><Field label="Nama pelapor (opsional)"><input name="nama_pelapor" maxLength={150}/></Field>
        <Field label="Nomor HP (opsional)"><input name="no_hp_pelapor" type="tel" maxLength={30} placeholder="08…"/></Field></div>
      <Field label="Foto (opsional, maksimal 5)"><input type="file" name="foto" accept="image/jpeg,image/png,image/webp" multiple/></Field>
      <ActionNotice alert={action.alert}/>
      <div><button className="button primary" disabled={action.busy} type="submit">{action.busy ? 'Mengirim…' : 'Kirim laporan'}</button></div>
    </form></Card>
  </Page>
}

export function PublicReports({ own = false, staff = false }: { own?: boolean; staff?: boolean }) {
  return <Page title={own ? 'Laporan Saya' : 'Laporan Publik'} description={own
      ? 'Riwayat laporan yang dikirim dari browser ini, termasuk laporan tertunda dan ditolak.'
      : 'Laporan yang telah diverifikasi Petugas dan status penanganannya.'}
    action={staff ? undefined : <Link className="button outline" to={own ? '/laporan' : '/laporan/saya'}>{own ? 'Laporan Publik' : 'Laporan Saya'}</Link>}>
    <ReportList mode={own ? 'saya' : 'publik'} detail="/laporan"/>
  </Page>
}

export function Announcements() {
  const [region, setRegion] = useState(EMPTY_REGION)
  const [category, setCategory] = useState('')
  const [label, setLabel] = useState('')
  const { data, busy, error } = useData<Announcement[]>(query('/pengumuman', { kategori: category, label, ...region }), 0, 10000)
  return <Page title="Pengumuman" description="Informasi, imbauan, peringatan, dan evakuasi dari Petugas.">
    <div className="stack"><Card><div className="fields">
      <Field label="Label"><select value={label} onChange={event => setLabel(event.target.value)}><option value="">Semua label</option>
        {LABEL.map(item => <option key={item}>{item}</option>)}</select></Field>
      <CategoryField optional selected={category} change={setCategory}/>
    </div><details className="filter-more"><summary>Filter wilayah</summary><RegionFields selection={region} onChange={setRegion}/></details></Card>
    <Load busy={busy} error={error}/>
    {data && (data.length ? <div className="announcements">{data.map(row => <AnnouncementCard key={row.id_pengumuman} row={row}/>)}</div>
      : <Card><Empty text="Tidak ada pengumuman pada filter ini."/></Card>)}</div>
  </Page>
}

export function Login({ session, reload }: { session: Account | null; reload: () => Promise<Account | null> }) {
  const action = useAction()
  const navigate = useNavigate()
  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const form = Object.fromEntries(toForm(event))
    void action.run(async () => {
      await api('/masuk', 'POST', form)
      await reload()
      navigate('/panel', { replace: true })
    })
  }
  return <Page title="Masuk" description="Khusus Petugas, Relawan, dan Admin.">
    <Card className="narrow">{session ? <Link className="button primary" to="/panel">Buka dashboard</Link> :
      <form className="stack" onSubmit={submit}>
        <Field label="Username"><input name="username" autoComplete="username" required maxLength={80}/></Field>
        <Field label="Kata sandi"><input name="password" type="password" autoComplete="current-password" required maxLength={72}/></Field>
        <ActionNotice alert={action.alert}/>
        <button className="button primary" type="submit" disabled={action.busy}>{action.busy ? 'Memproses…' : 'Masuk'}</button>
        <Link to="/lapor" className="text-link">Lapor sebagai warga</Link>
      </form>}</Card>
  </Page>
}
