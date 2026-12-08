import { useEffect, useState, type FormEvent, type ReactNode } from 'react'
import { ArrowLeft, ArrowRight, FileSearch } from 'lucide-react'
import { Link, useSearchParams } from 'react-router'
import {
  EMPTY_REGION, formatDate, PUBLIC_STATUS, query, STATUS, ticket, useData,
  type Category, type Option, type Photo, type Region, type Reports, type Log,
} from './api'

export function Page({ title, description, children, action }: { title: string; description?: string; children: ReactNode; action?: ReactNode }) {
  return <section><div className="page-head"><div><h1>{title}</h1>{description && <p>{description}</p>}</div>{action}</div>{children}</section>
}

export function Card({ children, title, className = '' }: { children: ReactNode; title?: string; className?: string }) {
  return <section className={`card ${className}`}>{title && <h2>{title}</h2>}{children}</section>
}

export function Notice({ children, ok = false }: { children: ReactNode; ok?: boolean }) {
  return <div className={`notice ${ok ? 'ok' : 'error'}`} role={ok ? 'status' : 'alert'}>{children}</div>
}

export function ActionNotice({ alert }: { alert: { ok: boolean; text: string } | null }) {
  return alert ? <Notice ok={alert.ok}>{alert.text}</Notice> : null
}

export function Empty({ text = 'Belum ada data.' }: { text?: string }) {
  return <div className="empty"><FileSearch size={24} aria-hidden="true"/><p>{text}</p></div>
}

export function Load({ busy, error }: { busy: boolean; error: string }) {
  if (error) return <Notice>{error}</Notice>
  return busy ? <p className="muted" role="status">Memuat data…</p> : null
}

export function Tag({ text }: { text: string }) {
  const tone = ['Ditolak','Evakuasi'].includes(text) ? 'red' :
    ['Tertunda','Peringatan'].includes(text) ? 'orange' :
    ['Case Closed','Selesai Ditangani','Aktif'].includes(text) ? 'green' : 'blue'
  return <span className={`tag ${tone}`}>{text}</span>
}

export function Field({ label, children }: { label: string; children: ReactNode }) {
  return <label className="field"><span>{label}</span>{children}</label>
}

export function RegionFields({ selection, onChange, required = false }: {
  selection: Region; onChange: (value: Region) => void; required?: boolean
}) {
  const levels = ['provinsi', 'kota', 'kecamatan', 'kelurahan'] as const
  const paths = [
    '/wilayah/provinsi', selection.provinsi && query('/wilayah/kota', { induk: selection.provinsi }),
    selection.kota && query('/wilayah/kecamatan', { induk: selection.kota }),
    selection.kecamatan && query('/wilayah/kelurahan', { induk: selection.kecamatan }),
  ]
  const provinces = useData<Option[]>(paths[0])
  const cities = useData<Option[]>(paths[1] || null)
  const districts = useData<Option[]>(paths[2] || null)
  const villages = useData<Option[]>(paths[3] || null)
  const data = [provinces, cities, districts, villages]
  const labels = ['Provinsi', 'Kabupaten/Kota', 'Kecamatan', 'Kelurahan/Desa']

  function update(index: number, id: string) {
    const next = { ...selection }
    levels.slice(index).forEach((level, offset) => { next[level] = offset === 0 ? id : '' })
    onChange(next)
  }
  return <><div className="fields region">{levels.map((level, i) => <Field key={level} label={labels[i]}>
    <select required={required} value={selection[level]} onChange={event => update(i, event.target.value)} disabled={!paths[i] || data[i].busy}>
      <option value="">{data[i].busy ? 'Memuat…' : `Pilih ${labels[i].toLowerCase()}`}</option>
      {data[i].data?.map(row => <option key={row.id} value={row.id}>{row.nama}</option>)}
    </select>
  </Field>)}</div>{data.find(item => item.error)?.error && <Notice>{data.find(item => item.error)?.error}</Notice>}</>
}

export function CategoryField({ selected, change, optional = false, all = false }: {
  selected?: string; change?: (id: string) => void; optional?: boolean; all?: boolean
}) {
  const { data, busy, error } = useData<Category[]>(all ? '/kategori?semua=1' : '/kategori')
  return <><Field label="Jenis Bencana"><select name="id_bencana" required={!optional} disabled={busy}
    {...(selected !== undefined ? { value: selected } : {})} onChange={event => change?.(event.target.value)}>
    <option value="">{busy ? 'Memuat…' : optional ? 'Semua jenis' : 'Pilih jenis bencana'}</option>
    {data?.map(row => <option key={row.id_bencana} value={row.id_bencana}>{row.nama_bencana}{all && row.status === 'Nonaktif' ? ' (nonaktif)' : ''}</option>)}
  </select></Field>{error && <Notice>{error}</Notice>}</>
}

export function Pages({ page, total, onPage }: { page: number; total: number; onPage: (page: number) => void }) {
  return <div className="pages"><span className="muted">{total} laporan · Halaman {page} dari {Math.max(1, Math.ceil(total / 20))}</span>
    <div className="actions">
      <button disabled={page <= 1} type="button" className="button outline small" onClick={() => onPage(page - 1)} aria-label="Halaman sebelumnya"><ArrowLeft size={17}/></button>
      <button disabled={page * 20 >= total} type="button" className="button outline small" onClick={() => onPage(page + 1)} aria-label="Halaman berikutnya"><ArrowRight size={17}/></button>
    </div></div>
}

export function ReportList({ mode, detail, forcedStatus, refresh = 0, picked, pick }: {
  mode: 'publik' | 'saya' | 'wilayah' | 'admin'; detail: string; forcedStatus?: string; refresh?: number
  picked?: string[]; pick?: (list: string[]) => void
}) {
  const [params, setParams] = useSearchParams()
  const status = forcedStatus || params.get('status') || ''
  const official = params.get('resmi') || ''
  const page = Math.max(1, Number(params.get('halaman')) || 1)
  const [text, setText] = useState(params.get('q') || '')
  const [region, setRegion] = useState<Region>(EMPTY_REGION)
  const [category, setCategory] = useState('')
  useEffect(() => { setText(params.get('q') || '') }, [params])
  const path = query('/laporan', { mode, status, resmi: official, q: params.get('q') || '', ...region, kategori: category, halaman: page })
  const isQueue = mode === 'wilayah' && forcedStatus === 'Tertunda'
  const { data, error, busy } = useData<Reports>(path, refresh, mode === 'publik' || mode === 'saya' || isQueue ? 10000 : 0)

  function setFilter(key: string, text: string) {
    const next = new URLSearchParams(params)
    if (text) next.set(key, text)
    else next.delete(key)
    if (key !== 'halaman') next.delete('halaman')
    setParams(next)
  }

  return <div className="stack"><Card>
    <form className="filter-row" onSubmit={event => { event.preventDefault(); setFilter('q', text.trim()) }}>
      <Field label="Cari laporan"><input value={text} onChange={event => setText(event.target.value)} placeholder="Judul, kelurahan, atau nomor" maxLength={180}/></Field>
      {!forcedStatus && <Field label="Status"><select value={status} onChange={event => setFilter('status', event.target.value)}>
        <option value="">{official ? 'Semua status resmi' : 'Semua status'}</option>
        {(mode === 'publik' || official ? PUBLIC_STATUS : STATUS).map(item => <option key={item}>{item}</option>)}
      </select></Field>}
      <button className="button primary" type="submit">Cari</button>
      {(params.size > 0 || category || region.provinsi) && <button type="button" className="button outline"
        onClick={() => { setParams({}); setText(''); setRegion(EMPTY_REGION); setCategory('') }}>Hapus filter</button>}
    </form>
    {(mode === 'publik' || mode === 'admin') && <details className="filter-more"><summary>Filter wilayah dan jenis</summary>
      <RegionFields selection={region} onChange={value => { setRegion(value); setFilter('halaman', '') }}/>
      <CategoryField optional all={mode === 'admin'} selected={category} change={value => { setCategory(value); setFilter('halaman', '') }}/>
    </details>}
  </Card>
  <Load busy={busy} error={error}/>
  {data && <Card className="table-card">{data.list.length ? <>
    <div className="table-scroll"><table><thead><tr>{pick && <th>Pilih</th>}<th>Laporan</th><th>Lokasi</th><th>Status</th><th>Waktu</th></tr></thead><tbody>
      {data.list.map(row => {
        const id = String(row.id_laporan)
        return <tr key={id}>{pick && picked && <td><input type="checkbox" aria-label={`Pilih ${ticket(id)}`}
          checked={picked.includes(id)} disabled={picked.length >= 20 && !picked.includes(id)}
          onChange={event => pick(event.target.checked ? [...picked, id] : picked.filter(item => item !== id))}/></td>}
          <td><Link to={`${detail}/${id}`} className="table-link">{row.judul_laporan}</Link><small>{ticket(id)} · {row.nama_bencana}</small></td>
          <td>{row.nama_kelurahan}<small>{row.nama_kota}</small></td><td><Tag text={row.status}/></td><td>{formatDate(row.waktu_laporan)}</td>
        </tr>
      })}
    </tbody></table></div>
    <Pages page={page} total={data.total} onPage={value => setFilter('halaman', String(value))}/>
  </> : <><Empty text="Tidak ada laporan yang cocok dengan filter."/>
    {page > 1 && <Pages page={page} total={data.total} onPage={value => setFilter('halaman', String(value))}/>}</>}</Card>}</div>
}

export function PhotoList({ photos }: { photos: Photo[] }) {
  if (!photos.length) return null
  const actual = photos.filter(photo => photo.tersedia)
  const dummy = photos.length - actual.length
  return <div className="stack compact">{actual.length > 0 && <div className="photos">
    {actual.map(photo => <a href={`/api/foto/${photo.id_foto}`} key={photo.id_foto} target="_blank" rel="noreferrer">
      <img loading="lazy" src={`/api/foto/${photo.id_foto}`} alt="Foto bukti laporan"/>
    </a>)}
  </div>}{dummy > 0 && <p className="muted">{dummy} foto contoh pada data awal.</p>}</div>
}

export function LogList({ rows, showActor = false }: { rows: Log[]; showActor?: boolean }) {
  return rows.length ? <ol className="timeline">{rows.map(row => <li key={row.id_log}>
    <strong>{row.aksi === 'Verifikasi' ? 'Diverifikasi sebagai Resmi' : row.aksi}</strong>
    <small>{formatDate(row.waktu_log)}{showActor ? ` · ${row.aktor} (${row.peran_aktor})` : ''}{row.id_laporan ? ` · ${ticket(row.id_laporan)}` : ''}</small>
    {row.status_akhir && <Tag text={row.status_akhir}/>}
    {showActor && row.detail && <p className="multiline">{row.detail}</p>}
  </li>)}</ol> : <Empty text="Belum ada catatan."/>
}

export function toForm(event: FormEvent<HTMLFormElement>) { return new FormData(event.currentTarget) }
