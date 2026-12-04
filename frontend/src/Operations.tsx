import { useState, type FormEvent } from 'react'
import { ArrowRight, Download } from 'lucide-react'
import { Link } from 'react-router'
import {
  api, EMPTY_REGION, formatDate, LABEL, query, ticket, useAction, useData,
  type Account, type ID, type Log, type Reports, type Summary,
} from './api'
import { ActionNotice, Card, CategoryField, Empty, Field, Load, LogList, Page, RegionFields, ReportList, toForm } from './components'
import { VerificationControls } from './Detail'

export function Dashboard({ user }: { user: Account }) {
  const admin = user.peran === 'Admin'
  const { data, busy, error } = useData<Summary>(`/ringkasan?mode=${admin ? 'admin' : 'wilayah'}`)
  const counters: { key: keyof Summary; label: string; url: string }[] = [
    { key: 'semua', label: 'Total laporan', url: '/panel/laporan' },
    { key: 'resmi', label: 'Laporan resmi', url: '/panel/laporan?resmi=1' },
    { key: 'sedang', label: 'Sedang ditangani', url: '/panel/laporan?status=Sedang+Ditangani' },
    { key: 'tutup', label: 'Kasus ditutup', url: '/panel/laporan?status=Case+Closed' },
  ]
  if (user.peran !== 'Relawan') counters.splice(2, 0, { key: 'tertunda', label: 'Menunggu verifikasi',
    url: admin ? '/panel/laporan?status=Tertunda' : '/panel/verifikasi' })
  return <Page title={`Dashboard ${user.peran}`} description={user.nama_kelurahan ? `Kelurahan penugasan: ${user.nama_kelurahan}` : 'Ringkasan laporan dari semua wilayah.'}>
    <div className="stack">
      <Load busy={busy} error={error}/>
      {data && <div className="metrics">{counters.map(item => <Link className="metric" to={item.url} key={item.key}>
        <span>{item.label}</span><strong>{data[item.key]}</strong><ArrowRight size={17}/>
      </Link>)}</div>}
      <Card title={admin ? 'Kelola data' : 'Pekerjaan lapangan'}>
        <div className="actions">
          {user.peran === 'Petugas' && <Link to="/panel/verifikasi" className="button primary">Buka antrean verifikasi</Link>}
          <Link to="/panel/laporan" className="button outline">{admin ? 'Semua laporan' : 'Laporan wilayah'}</Link>
          {admin && <><Link to="/panel/impor" className="button outline">Impor data</Link><Link to="/panel/akun/petugas" className="button outline">Kelola akun</Link></>}
          <Link to="/panel/log" className="button outline">Lihat log</Link>
        </div>
      </Card>
    </div>
  </Page>
}

export function OperationalReports({ user }: { user: Account }) {
  return <Page title={user.peran === 'Admin' ? 'Semua Laporan' : 'Laporan Wilayah'}
    description={user.peran === 'Admin' ? 'Lihat laporan di semua status. Laporan Case Closed bisa dikoreksi dari detailnya.' : `Daftar laporan untuk ${user.nama_kelurahan}.`}>
    <ReportList mode={user.peran === 'Admin' ? 'admin' : 'wilayah'} detail="/panel/laporan"/>
  </Page>
}

export function Queue() {
  const [picked, setPicked] = useState<string[]>([])
  const [revision, setRevision] = useState(0)
  return <Page title="Verifikasi Laporan" description="Periksa detail laporan yang masuk dari kelurahan penugasan.">
    <div className="stack">
      <Card title={`${picked.length} laporan dipilih`}>
        <VerificationControls ids={picked} done={() => { setPicked([]); setRevision(value => value + 1) }}/>
      </Card>
      <ReportList mode="wilayah" detail="/panel/laporan" forcedStatus="Tertunda" refresh={revision} picked={picked} pick={setPicked}/>
    </div>
  </Page>
}

function ReportReference({ scope, user }: { scope: string; user: Account }) {
  const { data } = useData<Reports>(scope ? query('/laporan', { mode: user.peran === 'Admin' ? 'admin' : 'wilayah', resmi: '1', kelurahan: scope }) : null)
  return <Field label="ID laporan terkait (opsional)">
    <input name="id_laporan" list="laporan-terkait" inputMode="numeric" pattern="[1-9][0-9]*" maxLength={20}
      placeholder="Contoh: 1 untuk APPB-00001"/>
    <datalist id="laporan-terkait">{data?.list.map(row => <option key={row.id_laporan} value={String(row.id_laporan)}>
      {ticket(row.id_laporan)} · {row.judul_laporan}
    </option>)}</datalist>
  </Field>
}

export function Publish({ user }: { user: Account }) {
  const action = useAction()
  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const form = event.currentTarget
    const fields = Object.fromEntries(toForm(event))
    void action.run(async () => {
      await api('/pengumuman', 'POST', fields)
      form.reset()
    }, 'Pengumuman diterbitkan.')
  }
  return <Page title="Buat Pengumuman" description={`Pengumuman ditujukan untuk ${user.nama_kelurahan} dan langsung tampil di halaman publik.`}
    action={<Link className="button outline" to="/pengumuman">Lihat pengumuman</Link>}>
    <Card className="form-card"><form className="stack" onSubmit={submit}>
      <Field label="Judul pengumuman"><input name="judul" minLength={8} maxLength={180} required/></Field>
      <div className="fields"><Field label="Label"><select name="label" required>{LABEL.map(item => <option key={item}>{item}</option>)}</select></Field>
        <CategoryField/></div>
      <ReportReference scope={user.id_kelurahan || ''} user={user}/>
      <Field label="Isi pengumuman"><textarea name="deskripsi" rows={5} required minLength={20} maxLength={10000}/></Field>
      <ActionNotice alert={action.alert}/>
      <div><button className="button primary" disabled={action.busy}>Terbitkan</button></div>
    </form></Card>
  </Page>
}

type Aid = {
  list: { id_bantuan: ID; id_laporan: ID | null; sumber: string; jenis_bantuan: string; jumlah: number; waktu_catat: string; nama_kelurahan: string; pencatat: string }[]
  recap: { id: ID | null; tujuan: string; kiriman: ID }[]
}

export function AidPage({ user }: { user: Account }) {
  const [region, setRegion] = useState(EMPTY_REGION)
  const [group, setGroup] = useState('wilayah')
  const [revision, setRevision] = useState(0)
  const action = useAction()
  const area = user.id_kelurahan || region.kelurahan
  const data = useData<Aid>(query('/bantuan', { kelompok: group, kelurahan: area }), revision)
  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const form = event.currentTarget
    const fields = Object.fromEntries(toForm(event))
    void action.run(async () => {
      if (!area) throw new Error('Pilih kelurahan tujuan.')
      await api('/bantuan', 'POST', { ...fields, id_kelurahan: area })
      form.reset()
      setRevision(value => value + 1)
    }, 'Bantuan dicatat.')
  }
  return <Page title="Data Bantuan" description="Catat pengiriman bantuan dan lihat rekap menurut kelurahan atau laporan.">
    <div className="stack"><Card title="Catat bantuan"><form className="stack" onSubmit={submit}>
      {user.peran === 'Admin' ? <RegionFields selection={region} onChange={setRegion} required/> : <p className="muted">Kelurahan tujuan: {user.nama_kelurahan}</p>}
      <div className="fields"><Field label="Sumber bantuan"><input name="sumber" required maxLength={150}/></Field>
        <Field label="Jenis bantuan"><input name="jenis_bantuan" required maxLength={150}/></Field>
        <Field label="Jumlah"><input name="jumlah" type="number" min={1} max={4294967295} step={1} required/></Field>
        <ReportReference key={area} scope={area} user={user}/></div>
      <ActionNotice alert={action.alert}/>
      <div><button className="button primary" disabled={action.busy}>Simpan bantuan</button></div>
    </form></Card>
    <Card title="Rekap bantuan">
      <Field label="Kelompokkan"><select value={group} onChange={event => setGroup(event.target.value)}>
        <option value="wilayah">Per kelurahan</option><option value="laporan">Per laporan</option>
      </select></Field>
      <Load busy={data.busy} error={data.error}/>
      {data.data && (data.data.recap.length ? <ul className="recap">
        {data.data.recap.map(row => <li key={row.id ?? 'kosong'}><strong>{row.tujuan}</strong><span>{row.kiriman} kiriman</span></li>)}
      </ul> : <Empty/>)}
    </Card>
    {data.data?.list.length ? <Card title="Daftar bantuan"><div className="table-scroll"><table>
      <thead><tr><th>Jenis</th><th>Sumber</th><th>Jumlah</th><th>Kelurahan</th><th>Laporan</th><th>Pencatat</th></tr></thead>
      <tbody>{data.data.list.map(row => <tr key={row.id_bantuan}><td>{row.jenis_bantuan}</td><td>{row.sumber}</td><td>{row.jumlah}</td>
        <td>{row.nama_kelurahan}</td><td>{row.id_laporan ? ticket(row.id_laporan) : '—'}</td><td>{row.pencatat}<small>{formatDate(row.waktu_catat)}</small></td></tr>)}</tbody>
    </table></div></Card> : null}</div>
  </Page>
}

export function Logs() {
  const [text, setText] = useState('')
  const [search, setSearch] = useState('')
  const [caseText, setCaseText] = useState('')
  const [caseId, setCaseId] = useState('')
  const [role, setRole] = useState('')
  const idLaporan = caseId.replace(/^APPB-0*/i, '')
  const filters = { q: search, peran: role, id_laporan: idLaporan }
  const path = query('/log', filters)
  const { data, busy, error } = useData<Log[]>(path)
  return <Page title="Log Penanganan" description="Telusuri aktivitas per kasus sesuai hak akses dan ekspor hasil pencarian."
    action={<a className="button outline" href={query('/api/log', { ...filters, format: 'csv' })}><Download size={17}/> Ekspor CSV</a>}>
    <div className="stack"><Card><form className="filter-row" onSubmit={event => {
      event.preventDefault()
      setSearch(text.trim())
      setCaseId(caseText.trim())
    }}>
      <Field label="Cari log"><input value={text} onChange={event => setText(event.target.value)} maxLength={150} placeholder="Aktor, tiket, atau tindakan"/></Field>
      <Field label="Kasus"><input value={caseText} onChange={event => setCaseText(event.target.value)} maxLength={30} placeholder="APPB-00001"/></Field>
      <Field label="Peran"><select value={role} onChange={event => setRole(event.target.value)}>
        <option value="">Semua peran</option>{['Warga','Petugas','Relawan','Admin','Sistem'].map(item => <option key={item}>{item}</option>)}</select></Field>
      <button className="button primary">Cari</button>
      {(search || caseId || role) && <button type="button" className="button outline" onClick={() => {
        setText(''); setSearch(''); setCaseText(''); setCaseId(''); setRole('')
      }}>Hapus filter</button>}
    </form></Card>
    <Load busy={busy} error={error}/>{data && <Card><LogList rows={data} showActor/></Card>}</div>
  </Page>
}
