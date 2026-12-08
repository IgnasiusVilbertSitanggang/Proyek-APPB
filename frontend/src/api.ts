import { useEffect, useState } from 'react'

export type Account = {
  id: number
  nama: string
  username: string
  peran: 'Admin' | 'Petugas' | 'Relawan'
  id_kelurahan: string | null
  nama_kelurahan: string | null
}
export type Region = { provinsi: string; kota: string; kecamatan: string; kelurahan: string }
export type Option = { id: string; nama: string }
export type Category = { id_bencana: number; nama_bencana: string; deskripsi: string | null; status: string }
export type ID = string | number
export const EMPTY_REGION = { provinsi: '', kota: '', kecamatan: '', kelurahan: '' }
export type RegionIds = { id_provinsi?: string; id_kota?: string; id_kecamatan?: string; id_kelurahan?: string }
export const regionFrom = (row: RegionIds): Region => ({
  provinsi: row.id_provinsi || '', kota: row.id_kota || '', kecamatan: row.id_kecamatan || '', kelurahan: row.id_kelurahan || '',
})

export const PENANGANAN = ['Belum Ditangani', 'Sedang Ditangani', 'Selesai Ditangani', 'Tidak Memerlukan Tindak Lanjut'] as const
export const PUBLIC_STATUS = [...PENANGANAN, 'Case Closed']
export const STATUS = ['Tertunda', 'Ditolak', ...PUBLIC_STATUS]
export const LABEL = ['Informasi', 'Imbauan', 'Peringatan', 'Evakuasi']
export const COUNTS = [
  ['jumlah_luka', 'Luka-luka'], ['jumlah_hilang', 'Hilang'], ['jumlah_meninggal', 'Meninggal'],
  ['jumlah_mengungsi', 'Mengungsi'], ['jumlah_selamat', 'Selamat'],
] as const

export type ReportRow = {
  id_laporan: ID
  judul_laporan: string
  status: string
  waktu_laporan: string
  nama_bencana: string
  nama_kelurahan: string
  nama_kecamatan: string
  nama_kota: string
  nama_provinsi: string
}
export type Reports = { list: ReportRow[]; total: number; halaman: number }
export type Summary = Record<'semua' | 'resmi' | 'tertunda' | 'sedang' | 'tutup', ID>
export type Announcement = {
  id_pengumuman: ID; id_laporan: ID | null; judul: string; label: string; deskripsi: string
  nama_kelurahan: string; nama_kota: string; nama_bencana: string; waktu_diumumkan: string
}
export type Photo = { id_foto: ID; id_pembaruan: ID | null; tersedia: boolean }
export type Log = {
  id_log: ID; id_laporan?: ID; aksi: string; detail?: string; waktu_log: string
  aktor?: string; peran_aktor?: string; status_awal?: string; status_akhir?: string
}
export type ReportDetail = ReportRow & Record<(typeof COUNTS)[number][0], number> & {
  id_kelurahan: string; id_bencana: number; deskripsi: string; alamat: string; jumlah_korban: ID
  nama_petugas: string | null; nama_pelapor: string | null; no_hp_pelapor: string | null; alasan_penolakan: string | null
  waktu_verifikasi: string | null; waktu_penutupan: string | null; ringkasan_penutupan: string | null
  boleh_susulan: boolean; foto: Photo[]; riwayat: Log[]
  pembaruan: { id_pembaruan: ID; nama_pengirim: string | null; deskripsi: string; waktu_pembaruan: string }[]
}

export function query(path: string, values: Record<string, string | number | undefined>) {
  const parameters = new URLSearchParams()
  for (const [key, value] of Object.entries(values)) {
    if (value !== undefined && value !== '') parameters.set(key, String(value))
  }
  return parameters.size ? `${path}?${parameters}` : path
}

export async function api<T>(path: string, method = 'GET', body?: object, signal?: AbortSignal): Promise<T> {
  const isForm = body instanceof FormData
  let response: Response
  try {
    response = await fetch('/api' + path, {
      method,
      signal,
      headers: body && !isForm ? { 'Content-Type': 'application/json' } : undefined,
      body: body ? (isForm ? body : JSON.stringify(body)) : undefined,
    })
  } catch (error) {
    if (signal?.aborted) throw error
    throw new Error('API tidak dapat dijangkau. Pastikan APPB sedang dijalankan.')
  }
  const result = await response.json().catch(() => null)
  if (!response.ok || (result === null && path !== '/sesi')) {
    throw new Error(result?.pesan || 'Permintaan gagal. Periksa apakah backend dan MySQL sedang aktif.')
  }
  return result as T
}

export function useData<T>(path: string | null, revision = 0, poll = 0) {
  const [state, setState] = useState<{ path: string; data: T | null; error: string }>({ path: '', data: null, error: '' })
  useEffect(() => {
    if (!path) return
    const controller = new AbortController()
    let pending = false
    const load = async () => {
      if (pending) return
      pending = true
      try {
        const data = await api<T>(path, 'GET', undefined, controller.signal)
        if (!controller.signal.aborted) setState({ path, data, error: '' })
      } catch (error) {
        if (!controller.signal.aborted) setState(old => ({ path, data: old.path === path ? old.data : null, error: message(error) }))
      } finally {
        pending = false
      }
    }
    void load()
    const timer = poll ? window.setInterval(load, poll) : undefined
    return () => {
      controller.abort()
      window.clearInterval(timer)
    }
  }, [path, revision, poll])
  const current = state.path === path
  return { data: current ? state.data : null, error: current ? state.error : '', busy: !!path && !current }
}

export function message(error: unknown) {
  return error instanceof Error ? error.message : 'Terjadi kesalahan.'
}

export function useAction() {
  const [busy, setBusy] = useState(false)
  const [alert, setAlert] = useState<{ ok: boolean; text: string } | null>(null)
  async function run(task: () => Promise<void>, success = '') {
    setBusy(true)
    setAlert(null)
    try {
      await task()
      if (success) setAlert({ ok: true, text: success })
    } catch (error) {
      setAlert({ ok: false, text: message(error) })
    } finally {
      setBusy(false)
    }
  }
  return { run, busy, alert }
}

export function ticket(id: ID) { return 'APPB-' + String(id).padStart(5, '0') }
export function formatDate(date: string | null) {
  if (!date) return '—'
  const [y, m, d] = date.slice(0, 10).split('-').map(Number)
  if (!y || !m || !d) return date
  const fmt = new Intl.DateTimeFormat('id-ID', { dateStyle: 'medium', timeZone: 'UTC' })
  return fmt.format(new Date(Date.UTC(y, m - 1, d))) + (date.length > 10 ? ' · ' + date.slice(11, 16) : '')
}
