import { useState, type FormEvent } from 'react'
import { Download, Pencil } from 'lucide-react'
import { Link, useParams, useSearchParams } from 'react-router'
import { api, EMPTY_REGION, formatDate, query, regionFrom, useAction, useData, type Category, type ID, type RegionIds } from './api'
import { ActionNotice, Card, CategoryField, Empty, Field, Load, Page, RegionFields, Tag, toForm } from './components'

type Operator = RegionIds & { id: number; nama: string; username: string; kontak: string | null; instansi: string; status: string; nama_kelurahan: string }

function OperatorForm({ kind, item, done, cancel }: { kind: string; item: Operator | null; done: () => void; cancel: () => void }) {
  const [region, setRegion] = useState(item ? regionFrom(item) : EMPTY_REGION)
  const action = useAction()
  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const form = event.currentTarget
    const fields = Object.fromEntries(toForm(event))
    void action.run(async () => {
      if (!region.kelurahan) throw new Error('Pilih kelurahan penugasan.')
      await api(`/admin/akun/${kind}${item ? '/' + item.id : ''}`, item ? 'PATCH' : 'POST', { ...fields, id_kelurahan: region.kelurahan })
      if (!item) { form.reset(); setRegion(EMPTY_REGION) }
      done()
    }, item ? 'Akun diperbarui.' : 'Akun dibuat.')
  }
  return <Card title={item ? 'Ubah akun' : 'Tambah akun'}><form className="stack" onSubmit={submit}>
    <div className="fields"><Field label="Nama"><input name="nama" defaultValue={item?.nama} required minLength={3} maxLength={150}/></Field>
      <Field label="Username"><input name="username" defaultValue={item?.username} required minLength={3} maxLength={80} autoComplete="off"/></Field>
      <Field label={item ? 'Kata sandi baru (opsional)' : 'Kata sandi awal'}><input name="password" type="password"
        required={!item} minLength={8} maxLength={72} autoComplete="new-password"/></Field>
      <Field label="Kontak (opsional)"><input name="kontak" defaultValue={item?.kontak || ''} maxLength={30}/></Field>
      <Field label="Instansi"><input name="instansi" defaultValue={item?.instansi} required maxLength={150}/></Field>
      <Field label="Status akun"><select name="status" defaultValue={item?.status || 'Aktif'}><option>Aktif</option><option>Nonaktif</option></select></Field></div>
    <RegionFields selection={region} onChange={setRegion} required/>
    <ActionNotice alert={action.alert}/>
    <div className="actions"><button className="button primary" disabled={action.busy}>Simpan akun</button>
      {item && <button className="button outline" type="button" onClick={cancel}>Batal</button>}</div>
  </form></Card>
}

export function Operators() {
  const { jenis = 'petugas' } = useParams()
  const kind = jenis === 'relawan' ? 'relawan' : 'petugas'
  const label = kind === 'petugas' ? 'Petugas' : 'Relawan'
  return <OperatorPage key={kind} kind={kind} label={label}/>
}
function OperatorPage({ kind, label }: { kind: string; label: string }) {
  const [edit, setEdit] = useState<Operator | null>(null)
  const [revision, setRevision] = useState(0)
  const list = useData<Operator[]>(`/admin/akun/${kind}`, revision)
  const [search, setSearch] = useState('')
  const rows = list.data?.filter(row => `${row.nama} ${row.username} ${row.nama_kelurahan}`.toLowerCase().includes(search.toLowerCase().trim()))
  return <Page title={`Kelola ${label}`} description="Buat akun, atur kelurahan penugasan, dan ubah status keaktifan."
    action={<Link className="button outline" to={`/panel/impor?jenis=${kind}`}>Impor massal</Link>}>
    <div className="stack"><OperatorForm key={edit?.id ?? 'new'} kind={kind} item={edit} done={() => setRevision(value => value + 1)} cancel={() => setEdit(null)}/>
      <Card title={`Daftar ${label.toLowerCase()}`}>
        <Field label="Cari akun"><input value={search} onChange={event => setSearch(event.target.value)} placeholder="Nama, username, atau kelurahan"/></Field>
        <Load busy={list.busy} error={list.error}/>
        {rows && (rows.length ? <div className="table-scroll"><table>
          <thead><tr><th>Nama</th><th>Instansi</th><th>Kelurahan</th><th>Status</th><th>Aksi</th></tr></thead>
          <tbody>{rows.map(row => <tr key={row.id}><td><strong>{row.nama}</strong><small>{row.username}</small></td>
            <td>{row.instansi}</td><td>{row.nama_kelurahan}</td><td><Tag text={row.status}/></td>
            <td><button type="button" className="button outline small" onClick={() => { setEdit(row); window.scrollTo(0, 0) }} aria-label={`Ubah ${row.nama}`}><Pencil size={15}/> Ubah</button></td></tr>)}</tbody>
        </table></div> : <Empty/>)}
      </Card>
    </div>
  </Page>
}

export function Categories() {
  const [edit, setEdit] = useState<Category | null>(null)
  const [revision, setRevision] = useState(0)
  const list = useData<Category[]>('/kategori?semua=1', revision)
  const action = useAction()
  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const form = event.currentTarget
    const fields = Object.fromEntries(toForm(event))
    void action.run(async () => {
      await api(`/admin/kategori${edit ? '/' + edit.id_bencana : ''}`, edit ? 'PATCH' : 'POST', fields)
      if (!edit) form.reset()
      setEdit(null)
      setRevision(value => value + 1)
    }, 'Kategori disimpan.')
  }
  function remove(category: Category) {
    if (!window.confirm(`Hapus kategori ${category.nama_bencana}?`)) return
    void action.run(async () => {
      await api('/admin/kategori/' + category.id_bencana, 'DELETE')
      if (edit?.id_bencana === category.id_bencana) setEdit(null)
      setRevision(value => value + 1)
    }, 'Kategori dihapus.')
  }
  return <Page title="Kategori Bencana" description="Kategori aktif tersedia saat warga membuat laporan baru.">
    <div className="stack"><Card title={edit ? 'Ubah kategori' : 'Tambah kategori'}>
      <form className="stack" key={edit?.id_bencana || 'new'} onSubmit={submit}>
        <div className="fields"><Field label="Nama kategori"><input name="nama_bencana" required minLength={3} maxLength={100} defaultValue={edit?.nama_bencana}/></Field>
          <Field label="Status"><select name="status" defaultValue={edit?.status || 'Aktif'}><option>Aktif</option><option>Nonaktif</option></select></Field></div>
        <Field label="Deskripsi (opsional)"><textarea name="deskripsi" rows={2} maxLength={4000} defaultValue={edit?.deskripsi || ''}/></Field>
        <ActionNotice alert={action.alert}/>
        <div className="actions"><button className="button primary" disabled={action.busy}>Simpan kategori</button>
          {edit && <button type="button" className="button outline" onClick={() => setEdit(null)}>Batal</button>}</div>
      </form>
    </Card><Card title="Daftar kategori"><Load busy={list.busy} error={list.error}/>
      {list.data && (list.data.length ? <div className="table-scroll"><table>
        <thead><tr><th>Kode</th><th>Nama</th><th>Status</th><th>Aksi</th></tr></thead>
        <tbody>{list.data.map(row => <tr key={row.id_bencana}><td>{row.id_bencana}</td><td><strong>{row.nama_bencana}</strong><small>{row.deskripsi}</small></td>
          <td><Tag text={row.status}/></td><td><div className="actions"><button className="button small outline" type="button"
            onClick={() => { setEdit(row); window.scrollTo(0, 0) }}>Ubah</button>
            <button className="button small outline danger" type="button" disabled={action.busy} onClick={() => remove(row)}>Hapus</button></div></td></tr>)}</tbody>
      </table></div> : <Empty/>)}
    </Card></div>
  </Page>
}

type HistoricRow = RegionIds & {
  id_historis: ID; id_bencana: number; nama_bencana: string; nama_kelurahan: string; tanggal_kejadian: string
  jumlah_korban: number; jumlah_meninggal: number; jumlah_mengungsi: number; jumlah_rumah_rusak: number; sumber_data: string
}
const historyCounts = [
  ['jumlah_korban','Total korban'], ['jumlah_meninggal','Meninggal'],
  ['jumlah_mengungsi','Mengungsi'], ['jumlah_rumah_rusak','Rumah rusak'],
] as const

function HistoricalForm({ item, done, cancel }: { item: HistoricRow | null; done: () => void; cancel: () => void }) {
  const [region, setRegion] = useState(item ? regionFrom(item) : EMPTY_REGION)
  const [category, setCategory] = useState(item ? String(item.id_bencana) : '')
  const action = useAction()
  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const form = event.currentTarget
    const fields = Object.fromEntries(toForm(event))
    void action.run(async () => {
      if (!region.kelurahan) throw new Error('Pilih kelurahan kejadian.')
      await api(`/admin/historis${item ? '/' + item.id_historis : ''}`, item ? 'PATCH' : 'POST', { ...fields, id_kelurahan: region.kelurahan })
      if (!item) { form.reset(); setCategory(''); setRegion(EMPTY_REGION) }
      done()
    }, 'Data historis disimpan.')
  }
  return <Card title={item ? 'Ubah data historis' : 'Tambah data historis'}><form className="stack" onSubmit={submit}>
    <RegionFields selection={region} onChange={setRegion} required/>
    <div className="fields"><CategoryField all selected={category} change={setCategory}/>
      <Field label="Tanggal kejadian"><input name="tanggal_kejadian" type="date" required defaultValue={item?.tanggal_kejadian}/></Field>
      {historyCounts.map(([key, label]) => <Field key={key} label={label}>
        <input name={key} type="number" required min={0} max={4294967295} step={1} defaultValue={item?.[key] ?? 0}/></Field>)}</div>
    <Field label="Sumber data"><input name="sumber_data" required maxLength={180} defaultValue={item?.sumber_data}/></Field>
    <ActionNotice alert={action.alert}/>
    <div className="actions"><button className="button primary" disabled={action.busy}>Simpan data historis</button>
      {item && <button className="button outline" type="button" onClick={cancel}>Batal</button>}</div>
  </form></Card>
}

export function Historical() {
  const [edit, setEdit] = useState<HistoricRow | null>(null)
  const [revision, setRevision] = useState(0)
  const list = useData<HistoricRow[]>('/admin/historis', revision)
  return <Page title="Data Historis" description="Catat kejadian untuk rekap wilayah."
    action={<Link className="button outline" to="/panel/impor?jenis=historis">Impor data historis</Link>}>
    <div className="stack"><HistoricalForm key={edit?.id_historis || 'new'} item={edit}
      done={() => setRevision(value => value + 1)} cancel={() => setEdit(null)}/>
      <Card title="Daftar kejadian"><Load busy={list.busy} error={list.error}/>
        {list.data && (list.data.length ? <div className="table-scroll"><table>
          <thead><tr><th>Kejadian</th><th>Kelurahan</th><th>Sumber</th><th>Dampak</th><th>Aksi</th></tr></thead><tbody>
            {list.data.map(row => <tr key={row.id_historis}><td><strong>{row.nama_bencana}</strong><small>{formatDate(row.tanggal_kejadian)}</small></td>
              <td>{row.nama_kelurahan}</td><td>{row.sumber_data}</td><td>{row.jumlah_korban} korban<small>
                {row.jumlah_meninggal} meninggal · {row.jumlah_mengungsi} mengungsi · {row.jumlah_rumah_rusak} rumah rusak</small></td>
              <td><button className="button small outline" type="button" onClick={() => { setEdit(row); window.scrollTo(0, 0) }}>Ubah</button></td></tr>)}
          </tbody></table></div> : <Empty/>)}</Card>
    </div>
  </Page>
}

type ImportResult = { berhasil: number; gagal: number; hasil: { baris: number; berhasil: boolean; catatan: string }[] }
type ImportRun = { id_impor: ID; jenis_impor: string; nama_file: string; waktu_impor: string; nama_admin: string; jumlah_berhasil: number; jumlah_gagal: number }
const importTypes = { wilayah: 'Wilayah', petugas: 'Petugas', relawan: 'Relawan', historis: 'Data historis' }

export function Imports() {
  const [params, setParams] = useSearchParams()
  const selected = params.get('jenis') || 'wilayah'
  const kind = Object.keys(importTypes).includes(selected) ? selected : 'wilayah'
  return <ImportPage key={kind} kind={kind} choose={jenis => setParams({ jenis })}/>
}
function ImportPage({ kind, choose }: { kind: string; choose: (value: string) => void }) {
  const [file, setFile] = useState<File | null>(null)
  const [result, setResult] = useState<ImportResult | null>(null)
  const [saved, setSaved] = useState(false)
  const [revision, setRevision] = useState(0)
  const history = useData<ImportRun[]>('/admin/impor', revision)
  const action = useAction()

  function upload(preview: boolean) {
    if (!file) return
    const form = new FormData()
    form.append('berkas', file)
    void action.run(async () => {
      if (preview) setResult(null)
      const response = await api<ImportResult>(query(`/admin/impor/${kind}`, { pratinjau: preview ? '1' : '' }), 'POST', form)
      setResult(response)
      setSaved(!preview)
      if (!preview) setRevision(value => value + 1)
    })
  }
  function downloadErrors() {
    if (!result) return
    const content = ['Baris,Catatan', ...result.hasil.filter(row => !row.berhasil)
      .map(row => row.baris + ',"' + row.catatan.replaceAll('"', '""') + '"')].join('\r\n')
    const url = URL.createObjectURL(new Blob(['\uFEFF', content], { type: 'text/csv;charset=utf-8' }))
    const link = document.createElement('a')
    link.href = url
    link.download = 'baris_impor_gagal.csv'
    link.click()
    window.setTimeout(() => URL.revokeObjectURL(url), 1000)
  }
  return <Page title="Impor Data" description="Unggah CSV atau XLSX, periksa setiap baris, lalu simpan data yang valid. Template unduhan sudah berisi contoh. Impor wilayah cukup nama; kode dibuat otomatis.">
    <div className="stack"><Card title="Unggah berkas"><div className="stack">
      <div className="fields"><Field label="Jenis data"><select value={kind} onChange={event => choose(event.target.value)} disabled={action.busy}>
        {Object.entries(importTypes).map(([id, label]) => <option key={id} value={id}>{label}</option>)}</select></Field>
        <Field label="Berkas CSV atau XLSX"><input type="file" accept=".csv,.xlsx" disabled={action.busy}
          onChange={event => { setFile(event.target.files?.[0] || null); setResult(null); setSaved(false) }}/></Field></div>
      <div className="actions"><a className="button outline" href={`/api/admin/impor/${kind}/template`}><Download size={17}/> Unduh template CSV (ada contoh)</a>
        <button type="button" disabled={!file || action.busy} className="button primary" onClick={() => upload(true)}>{action.busy ? 'Memproses…' : 'Validasi berkas'}</button></div>
      <ActionNotice alert={action.alert}/>
    </div></Card>
    {result && <Card title={saved ? 'Hasil impor' : 'Pratinjau hasil validasi'}><div className="stack">
      <p><strong>{result.berhasil}</strong> {saved ? 'berhasil disimpan' : 'baris valid'} · <strong>{result.gagal}</strong> gagal</p>
      <div className="table-scroll import-result"><table><thead><tr><th>Baris</th><th>Status</th><th>Catatan</th></tr></thead><tbody>
        {result.hasil.map(row => <tr key={row.baris}><td>{row.baris}</td><td>{row.berhasil ? 'Valid' : 'Gagal'}</td><td>{row.catatan}</td></tr>)}
      </tbody></table></div><div className="actions">
        {!saved && <button className="button primary" disabled={action.busy || !result.berhasil} onClick={() => upload(false)}>Simpan baris valid</button>}
        {result.gagal > 0 && <button className="button outline" onClick={downloadErrors}><Download size={17}/> Unduh baris gagal</button>}
      </div>
    </div></Card>}
    <Card title="Riwayat impor"><Load busy={history.busy} error={history.error}/>
      {history.data && (history.data.length ? <div className="table-scroll"><table>
        <thead><tr><th>Berkas</th><th>Jenis</th><th>Hasil</th><th>Waktu</th></tr></thead><tbody>
          {history.data.map(row => <tr key={row.id_impor}><td><strong>{row.nama_file}</strong><small>{row.nama_admin}</small></td><td>{row.jenis_impor}</td>
            <td>{row.jumlah_berhasil} berhasil · {row.jumlah_gagal} gagal</td><td>{formatDate(row.waktu_impor)}</td></tr>)}
        </tbody></table></div> : <Empty/>)}
    </Card></div>
  </Page>
}
