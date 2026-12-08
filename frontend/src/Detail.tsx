import { useState, type FormEvent } from 'react'
import { ArrowLeft } from 'lucide-react'
import { Link, useParams, useSearchParams } from 'react-router'
import {
  api, COUNTS, formatDate, PENANGANAN, ticket, useAction, useData, type Account, type Log, type ReportDetail,
} from './api'
import { ActionNotice, Card, Empty, Field, Load, LogList, Notice, Page, PhotoList, Tag, toForm } from './components'

export function VerificationControls({ ids, done }: { ids: string[]; done: () => void }) {
  const action = useAction()
  const [reject, setReject] = useState(false)
  function submit(aksi: 'setujui' | 'tolak', alasan = '') {
    void action.run(async () => {
      await api('/verifikasi', 'POST', { id_laporan: ids, aksi, alasan })
      setReject(false)
      done()
    }, aksi === 'setujui' ? 'Laporan disahkan sebagai Resmi.' : 'Laporan ditolak.')
  }
  return <div className="stack compact">
    <div className="actions">
      <button type="button" className="button primary" disabled={action.busy || !ids.length} onClick={() => submit('setujui')}>Verifikasi (Jadikan Resmi)</button>
      <button type="button" className="button outline danger" disabled={action.busy || !ids.length} onClick={() => setReject(value => !value)}>{reject ? 'Batal menolak' : 'Tolak laporan'}</button>
    </div>
    {reject && <form className="stack compact" onSubmit={event => { event.preventDefault(); submit('tolak', String(toForm(event).get('alasan') || '')) }}>
      <Field label="Alasan penolakan"><textarea name="alasan" required minLength={10} maxLength={1000} rows={3}/></Field>
      <div><button className="button danger-solid" disabled={action.busy || !ids.length}>Konfirmasi penolakan</button></div>
    </form>}
    <ActionNotice alert={action.alert}/>
  </div>
}

function VictimFields({ report }: { report: ReportDetail }) {
  return <div className="fields victim-fields">{COUNTS.map(([key, label]) => <Field key={key} label={label}>
    <input required name={key} type="number" min={0} max={4294967295} step={1} defaultValue={report[key]}/>
  </Field>)}</div>
}

function ManageReport({ report, user, done }: { report: ReportDetail; user: Account; done: () => void }) {
  const action = useAction()
  const [showClose, setShowClose] = useState(false)
  const pending = report.status === 'Tertunda' && user.peran === 'Petugas'
  const closed = report.status === 'Case Closed'
  const canManage = user.peran !== 'Admin' && PENANGANAN.some(status => status === report.status)
  const canClose = user.peran === 'Petugas' && ['Selesai Ditangani','Tidak Memerlukan Tindak Lanjut'].includes(report.status)
  function submit(event: FormEvent<HTMLFormElement>, aksi: string) {
    event.preventDefault()
    const form = event.currentTarget
    const data = Object.fromEntries(new FormData(form))
    void action.run(async () => {
      await api(`/laporan/${report.id_laporan}/tindakan`, 'POST', { ...data, aksi })
      if (aksi === 'catatan') form.reset()
      if (aksi === 'tutup') setShowClose(false)
      done()
    }, 'Perubahan tersimpan.')
  }
  if (pending) return <Card title="Verifikasi laporan"><VerificationControls ids={[String(report.id_laporan)]} done={done}/></Card>
  if (closed && user.peran === 'Admin') return <Card title="Koreksi laporan">
    <form className="stack" key={JSON.stringify(COUNTS.map(([key]) => report[key])) + report.ringkasan_penutupan}
      onSubmit={event => submit(event, 'koreksi')}>
      <VictimFields report={report}/>
      <Field label="Ringkasan penutupan"><textarea name="ringkasan" defaultValue={report.ringkasan_penutupan || ''} required minLength={30} maxLength={4000} rows={4}/></Field>
      <Field label="Alasan koreksi"><textarea name="alasan" required minLength={15} maxLength={1000} rows={2}/></Field>
      <button className="button primary" disabled={action.busy}>Simpan koreksi</button>
    </form><ActionNotice alert={action.alert}/>
  </Card>
  if (!canManage) return null
  return <Card title="Penanganan laporan"><div className="stack">
    <form className="filter-row" key={report.status} onSubmit={event => submit(event, 'status')}>
      <Field label="Status penanganan"><select name="status" defaultValue={report.status}>
        {PENANGANAN.map(status => <option key={status}>{status}</option>)}</select></Field>
      <button className="button primary" disabled={action.busy}>Simpan status</button>
    </form>
    <form className="stack compact" onSubmit={event => submit(event, 'catatan')}>
      <Field label="Catatan lapangan"><textarea name="catatan" required maxLength={2000} rows={2}/></Field>
      <div><button className="button outline" disabled={action.busy}>Tambah ke log</button></div>
    </form>
    <form className="stack compact" key={JSON.stringify(COUNTS.map(([key]) => report[key]))} onSubmit={event => submit(event, 'korban')}>
      <h3>Pencatatan jumlah korban</h3><VictimFields report={report}/>
      <div><button className="button outline" disabled={action.busy}>Simpan jumlah korban</button></div>
    </form>
    {user.peran === 'Petugas' && <div className="stack compact">
      <div><button type="button" className="button outline" disabled={!canClose || action.busy}
        onClick={() => setShowClose(value => !value)}>{showClose ? 'Batal menutup' : 'Tutup laporan'}</button></div>
      {!canClose && <small className="muted">Laporan bisa ditutup setelah selesai ditangani atau ditandai tidak memerlukan tindak lanjut.</small>}
      {showClose && canClose && <form className="stack compact" onSubmit={event => submit(event, 'tutup')}>
        <Field label="Ringkasan penutupan"><textarea name="ringkasan" required minLength={30} maxLength={4000} rows={3}/></Field>
        <div><button className="button primary" disabled={action.busy}>Tutup dan kunci laporan</button></div>
      </form>}
    </div>}
    <ActionNotice alert={action.alert}/>
  </div></Card>
}

function FollowUp({ id, done }: { id: string; done: () => void }) {
  const action = useAction()
  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const form = event.currentTarget
    const data = new FormData(form)
    const photos = data.getAll('foto').filter(item => item instanceof File && item.size)
    data.delete('foto')
    photos.forEach(file => data.append('foto', file))
    void action.run(async () => {
      if (photos.length > 3) throw new Error('Pilih paling banyak 3 foto.')
      await api(`/laporan/${id}/susulan`, 'POST', data)
      form.reset()
      done()
    }, 'Pembaruan tersimpan.')
  }
  return <details className="filter-more"><summary>Tambah pembaruan</summary>
    <form className="stack compact" onSubmit={submit}>
      <Field label="Kondisi terbaru"><textarea name="deskripsi" minLength={10} maxLength={500} required rows={3}/></Field>
      <Field label="Nama pengirim (opsional)"><input name="nama_pengirim" maxLength={150}/></Field>
      <Field label="Foto (opsional, maksimal 3)"><input type="file" name="foto" accept="image/jpeg,image/png,image/webp" multiple/></Field>
      <div><button className="button primary" disabled={action.busy}>Kirim pembaruan</button></div>
      <ActionNotice alert={action.alert}/>
    </form>
  </details>
}

export function Detail({ user, internal = false }: { user: Account | null; internal?: boolean }) {
  const { id } = useParams()
  const [params] = useSearchParams()
  const [revision, setRevision] = useState(0)
  const { data, busy, error } = useData<ReportDetail>(id ? `/laporan/${id}${internal ? '?internal=1' : ''}` : null, revision, internal ? 0 : 10000)
  const logs = useData<Log[]>(id && internal ? `/laporan/${id}/log` : null, revision)
  const done = () => setRevision(value => value + 1)
  return <div className="stack">
    <Link className="text-link" to={internal ? '/panel/laporan' : '/laporan'}><ArrowLeft size={16}/> Kembali ke daftar laporan</Link>
    <Load busy={busy} error={error}/>
    {data && id && <Page title={data.judul_laporan} description={`${ticket(id)} · ${data.nama_bencana} · ${data.nama_kelurahan}, ${data.nama_kota}`}
      action={<Tag text={data.status}/>}>
      <div className="stack">
        {params.get('terkirim') === '1' && <Notice ok>Laporan terkirim. Kamu bisa memantaunya dari <Link to="/laporan/saya">Laporan Saya</Link>.</Notice>}
        {data.alasan_penolakan && <Notice>Alasan penolakan: {data.alasan_penolakan}</Notice>}
        {data.ringkasan_penutupan && <Notice ok>Ditutup {formatDate(data.waktu_penutupan)}. {data.ringkasan_penutupan}</Notice>}
        <div className="detail-grid"><div className="stack">
          <Card title="Ringkasan kejadian"><dl className="data-pairs">
            <div><dt>Alamat</dt><dd>{data.alamat}</dd></div><div><dt>Wilayah</dt><dd>{[data.nama_kelurahan,data.nama_kecamatan,data.nama_kota,data.nama_provinsi].join(', ')}</dd></div>
            <div><dt>Dilaporkan</dt><dd>{formatDate(data.waktu_laporan)}</dd></div><div><dt>Diverifikasi</dt><dd>{formatDate(data.waktu_verifikasi)}</dd></div>
            {data.nama_petugas && <div><dt>Petugas</dt><dd>{data.nama_petugas}</dd></div>}
            {data.nama_pelapor && <div><dt>Pelapor</dt><dd>{data.nama_pelapor}</dd></div>}
            {data.no_hp_pelapor && <div><dt>Nomor HP</dt><dd>{data.no_hp_pelapor}</dd></div>}
          </dl><p className="multiline">{data.deskripsi}</p>
          <PhotoList photos={data.foto.filter(photo => photo.id_pembaruan === null)}/></Card>
          <Card title="Jumlah korban"><div className="counts">
            {COUNTS.map(([key, label]) => <div key={key}><span>{label}</span><strong>{data[key]}</strong></div>)}
          </div><small className="muted">Total luka, hilang, dan meninggal: {data.jumlah_korban}</small></Card>
          <Card title="Pembaruan susulan"><div className="stack compact">{data.pembaruan.length ? data.pembaruan.map(row => <div className="update" key={row.id_pembaruan}>
            <small>{row.nama_pengirim || 'Anonim'} · {formatDate(row.waktu_pembaruan)}</small><p className="multiline">{row.deskripsi}</p>
            <PhotoList photos={data.foto.filter(photo => String(photo.id_pembaruan) === String(row.id_pembaruan))}/>
          </div>) : <Empty text="Belum ada pembaruan."/>}{data.boleh_susulan && <FollowUp id={id} done={done}/>}</div></Card>
          {user && internal && <ManageReport report={data} user={user} done={done}/>}
        </div><div className="stack">
          <Card title="Riwayat status"><LogList rows={data.riwayat}/></Card>
          {internal && <Card title="Log penanganan"><Load busy={logs.busy} error={logs.error}/>
            {logs.data && <LogList rows={logs.data} showActor/>}</Card>}
        </div></div>
      </div>
    </Page>}
  </div>
}
