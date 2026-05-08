<template>
  <div class="page-container admin-page">
    <!-- 没有 active 模板时的红色警告 -->
    <el-alert
      v-if="stats && stats.activeTemplateCount === 0"
      type="error"
      :closable="false"
      show-icon
      class="warn-banner"
    >
      <template #title>
        当前没有 <b>active</b> 状态的模板，跑批必然全部 failed
      </template>
      <template #default>
        请先到
        <el-button type="primary" link size="small" @click="goTemplates">「模板管理」</el-button>
        把至少一个模板的状态切换为 <b>active</b> 再来跑批。
      </template>
    </el-alert>

    <!-- 顶部状态条 -->
    <el-row :gutter="12">
      <el-col :xs="12" :sm="8" :md="4" v-for="card in statusCards" :key="card.key">
        <el-card shadow="hover" class="metric-card" :class="card.key" @click="onStatusFilter(card.key)">
          <div class="text-muted">{{ card.label }}</div>
          <div class="metric-value">{{ card.value }}</div>
          <div class="text-muted hint">{{ card.hint }}</div>
        </el-card>
      </el-col>
    </el-row>

    <el-row :gutter="12" style="margin-top: 12px">
      <!-- 左侧：按系列分组 -->
      <el-col :xs="24" :md="9">
        <el-card shadow="never" class="left-card">
          <template #header>
            <div class="flex-row">
              <span class="flex-grow">📚 按系列分组</span>
              <el-input
                v-model="seriesFilter"
                size="small"
                placeholder="过滤"
                clearable
                style="width: 120px"
              />
            </div>
          </template>
          <el-table
            :data="filteredSeriesStats"
            v-loading="statsLoading"
            size="small"
            border
            highlight-current-row
            @row-click="onSeriesClick"
            max-height="60vh"
          >
            <el-table-column prop="series_label" label="系列" min-width="120" class-name="mono" />
            <el-table-column label="样本" width="64" align="center">
              <template #default="{ row }">
                <span class="mono">{{ row.total }}</span>
              </template>
            </el-table-column>
            <el-table-column label="覆盖率" width="120">
              <template #default="{ row }">
                <el-progress
                  :percentage="cov(row)"
                  :stroke-width="8"
                  :status="covStatus(row)"
                  :show-text="false"
                />
                <span class="cov-text">{{ cov(row) }}%</span>
              </template>
            </el-table-column>
            <el-table-column label="状态" min-width="160">
              <template #default="{ row }">
                <el-tag v-if="row.parsed" type="success" size="small">✓{{ row.parsed }}</el-tag>
                <el-tag v-if="row.partial" type="warning" size="small">部{{ row.partial }}</el-tag>
                <el-tag v-if="row.mismatch" type="warning" size="small">≠{{ row.mismatch }}</el-tag>
                <el-tag v-if="row.failed" type="danger" size="small">✗{{ row.failed }}</el-tag>
                <el-tag v-if="row.pending" type="info" size="small">⏳{{ row.pending }}</el-tag>
              </template>
            </el-table-column>
          </el-table>
        </el-card>
      </el-col>

      <!-- 右侧：明细 -->
      <el-col :xs="24" :md="15">
        <el-card shadow="never">
          <template #header>
            <div class="flex-row">
              <span class="flex-grow">
                🧪 明细
                <span v-if="filter.series" class="mono filter-tag">· {{ filter.series }}</span>
                <span v-if="filter.status" class="filter-tag">· {{ statusText(filter.status) }}</span>
              </span>
              <el-button :icon="IconRefresh" @click="reloadAll">刷新</el-button>
              <el-button :icon="IconUpload" type="success" plain @click="openUpload">
                📥 批量上传金标
              </el-button>
              <el-dropdown trigger="click" @command="onBatch">
                <el-button type="primary" :icon="IconMagicStick">
                  跑批解析
                  <el-icon><IconArrowDown /></el-icon>
                </el-button>
                <template #dropdown>
                  <el-dropdown-menu>
                    <el-dropdown-item command="pending">仅待解析（{{ stats?.byStatus?.pending ?? 0 }}）</el-dropdown-item>
                    <el-dropdown-item command="failed">仅解析失败</el-dropdown-item>
                    <el-dropdown-item command="mismatch">仅不一致</el-dropdown-item>
                    <el-dropdown-item divided command="all">全部（最多按上限条数）</el-dropdown-item>
                  </el-dropdown-menu>
                </template>
              </el-dropdown>
            </div>
          </template>

          <div class="toolbar">
            <el-input
              v-model="query.keyword"
              placeholder="按型号 / 物料 / 系列搜索"
              clearable
              style="width: 240px"
              @keyup.enter="reloadList"
              @clear="reloadList"
            />
            <el-select v-model="filter.status" placeholder="状态" clearable style="width: 140px" @change="reloadList">
              <el-option label="待解析" value="pending" />
              <el-option label="全部命中" value="parsed" />
              <el-option label="部分命中" value="partial" />
              <el-option label="不一致" value="mismatch" />
              <el-option label="解析失败" value="failed" />
            </el-select>
            <el-input
              v-model="filter.brand"
              placeholder="品牌"
              clearable
              style="width: 120px"
              @keyup.enter="reloadList"
              @clear="reloadList"
            />
            <el-input-number v-model="batchLimit" :min="50" :max="1000" :step="50" size="small" />
            <span class="text-muted">本次上限</span>
          </div>

          <el-table
            :data="rows"
            v-loading="listLoading"
            border
            stripe
            size="small"
            @row-click="openDetail"
            highlight-current-row
          >
            <el-table-column prop="rowNo" label="#" width="60" />
            <el-table-column prop="modelCode" label="型号" min-width="180" class-name="mono" />
            <el-table-column prop="seriesLabel" label="系列" width="100" class-name="mono" />
            <el-table-column prop="brandHint" label="品牌" width="90" class-name="mono" />
            <el-table-column label="状态" width="100">
              <template #default="{ row }">
                <el-tag :type="statusType(row.parseStatus)" size="small">
                  {{ statusText(row.parseStatus) }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="parseTemplateCode" label="模板" min-width="160" class-name="mono" show-overflow-tooltip />
            <el-table-column label="操作" width="140" fixed="right">
              <template #default="{ row }">
                <el-button size="small" link type="primary" @click.stop="parseOne(row)">解析</el-button>
                <el-button size="small" link @click.stop="openDetail(row)">详情</el-button>
              </template>
            </el-table-column>
          </el-table>

          <div class="pager">
            <el-pagination
              v-model:current-page="query.page"
              v-model:page-size="query.size"
              :total="total"
              :page-sizes="[20, 50, 100, 200]"
              background
              layout="total, sizes, prev, pager, next, jumper"
              @current-change="reloadList"
              @size-change="reloadList"
            />
          </div>
        </el-card>
      </el-col>
    </el-row>

    <!-- 详情对话框 -->
    <el-dialog v-model="detailVisible" :title="`第 ${current?.rowNo} 行·解析详情`" width="780px" top="6vh">
      <div v-if="current">
        <el-descriptions :column="2" border size="small">
          <el-descriptions-item label="型号" :span="2">
            <span class="mono">{{ current.modelCode }}</span>
          </el-descriptions-item>
          <el-descriptions-item label="物料名称">{{ current.materialName }}</el-descriptions-item>
          <el-descriptions-item label="品牌推断">{{ current.brandHint || '-' }}</el-descriptions-item>
          <el-descriptions-item label="状态">
            <el-tag :type="statusType(current.parseStatus)" size="small">{{ statusText(current.parseStatus) }}</el-tag>
          </el-descriptions-item>
          <el-descriptions-item label="命中模板">{{ current.parseTemplateCode || '-' }}</el-descriptions-item>
        </el-descriptions>

        <el-tabs v-model="detailTab" style="margin-top: 12px">
          <el-tab-pane label="字段对账" name="diff">
            <el-table :data="diffRows" border size="small">
              <el-table-column prop="slot" label="段位" width="140" class-name="mono" />
              <el-table-column prop="gold" label="金标值" min-width="120" class-name="mono" />
              <el-table-column prop="parsed" label="解析值" min-width="120" class-name="mono" />
              <el-table-column label="结果" width="100">
                <template #default="{ row }">
                  <el-tag :type="diffTagType(row.kind)" size="small">{{ diffKindText(row.kind) }}</el-tag>
                </template>
              </el-table-column>
            </el-table>
          </el-tab-pane>
          <el-tab-pane label="金标 JSON" name="gold">
            <pre class="json-block">{{ formatJson(current.goldSlotsJson) }}</pre>
          </el-tab-pane>
          <el-tab-pane label="解析结果 JSON" name="result">
            <pre class="json-block">{{ formatJson(current.parseResultJson) }}</pre>
          </el-tab-pane>
          <el-tab-pane label="原始对账 JSON" name="raw">
            <pre class="json-block">{{ formatJson(current.parseDiffJson) }}</pre>
          </el-tab-pane>
        </el-tabs>
      </div>
      <template #footer>
        <el-button @click="detailVisible = false">关闭</el-button>
        <el-button type="primary" :loading="parseRowLoading" @click="parseCurrent">重跑解析</el-button>
      </template>
    </el-dialog>

    <!-- 批量上传金标对话框 -->
    <el-dialog v-model="uploadVisible" title="📥 批量上传金标 (Excel)" width="720px" top="6vh" :close-on-click-modal="false">
      <div class="upload-header-actions">
        <el-button
          type="success"
          plain
          size="small"
          :loading="templateDownloading"
          @click="onDownloadTemplate"
        >
          ⬇️ 下载填写模板
        </el-button>
        <span class="text-muted" style="font-size:12px">下载 Excel 模板，填入数据后再上传</span>
      </div>
      <el-divider style="margin: 8px 0" />
      <el-upload
        drag
        :auto-upload="false"
        :show-file-list="true"
        :limit="1"
        accept=".xlsx,.xls"
        :on-change="onPickFile"
        :on-remove="() => (uploadFile = null)"
        :file-list="uploadFileList"
      >
        <el-icon class="el-icon--upload"><IconUploadFilled /></el-icon>
        <div class="el-upload__text">将 <b>Excel (.xlsx)</b> 文件拖到此处，或<em>点击选择</em></div>
        <template #tip>
          <div class="text-muted upload-tip">
            · 第一行为<b>列头</b>（中文/英文均可），必填列 <code>model_code</code>（或中文「型号」）<br />
            · 可选列 <code>material_name / brand_hint / series_label / gold_slots_json / source_file</code> 等<br />
            · 重复 <code>model_code</code> 自动跳过；<code>gold_slots_json</code> 单元格含 series/brand 时会自动反填<br />
            · 后端解析使用 EasyExcel
          </div>
        </template>
      </el-upload>

      <!-- 上传后的报告 -->
      <div v-if="uploadReport" class="upload-report" :class="{ 'has-failed': uploadReport.failed > 0 }">
        <el-descriptions :column="4" border size="small">
          <el-descriptions-item label="总行">{{ uploadReport.total }}</el-descriptions-item>
          <el-descriptions-item label="新入库">
            <span style="color: #67c23a; font-weight: 600">{{ uploadReport.imported }}</span>
          </el-descriptions-item>
          <el-descriptions-item label="重复跳过">{{ uploadReport.skipped }}</el-descriptions-item>
          <el-descriptions-item label="校验失败">
            <span :style="{ color: uploadReport.failed ? '#f56c6c' : '#909399' }">{{ uploadReport.failed }}</span>
          </el-descriptions-item>
        </el-descriptions>

        <!-- 建模覆盖预估：当前 active 模板能直接解析多少条，pending/failed/mismatch 才是 W3 的工作对象 -->
        <el-alert
          v-if="stats"
          class="coverage-alert"
          :type="coverageAlertType"
          :closable="false"
          show-icon
        >
          <template #title>
            📊 金标全局状态：共 <b>{{ stats.total }}</b> 条金标；
            当前已正确解析 <b style="color:#67c23a">{{ stats.byStatus?.parsed ?? 0 }}</b> 条，
            尚需 W3 覆盖 <b style="color:#e6a23c">{{ pendingCount }}</b> 条
            （pending {{ stats.byStatus?.pending ?? 0 }} · failed {{ stats.byStatus?.failed ?? 0 }} · mismatch {{ stats.byStatus?.mismatch ?? 0 }}）。
          </template>
          点「立即建模」会对这 <b>{{ pendingCount }}</b> 条未解析的金标跑聚类建模，
          预计能新增 <b>{{ estimatedTemplateCount }}</b> 个左右的 draft 模板（每簇 ≥2 条才会产出模板）。
        </el-alert>

        <el-collapse v-if="uploadReport.errors?.length" style="margin-top: 8px">
          <el-collapse-item :title="`错误明细 (${uploadReport.errors.length})`" name="err">
            <ul class="error-list">
              <li v-for="(e, i) in uploadReport.errors.slice(0, 50)" :key="i">
                <span class="mono">行 {{ e.row }}</span> - {{ e.msg }}
              </li>
            </ul>
            <div v-if="uploadReport.errors.length > 50" class="text-muted">
              （仅显示前 50 条）
            </div>
          </el-collapse-item>
        </el-collapse>
      </div>

      <template #footer>
        <el-button @click="uploadVisible = false">关闭</el-button>
        <el-button :loading="uploading" type="primary" @click="onUploadSubmit">
          {{ uploadReport ? '重新上传' : '上传' }}
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox, ElNotification } from 'element-plus'
import type { UploadFile, UploadFiles } from 'element-plus'
import {
  Refresh as IconRefresh,
  MagicStick as IconMagicStick,
  ArrowDown as IconArrowDown,
  Upload as IconUpload,
  UploadFilled as IconUploadFilled
} from '@element-plus/icons-vue'
import { goldApi, type GoldDataset, type GoldImportReport, type GoldStats } from '@/api/admin/gold'
import { inductionApi } from '@/api/admin/induction'

const router = useRouter()
const goTemplates = () => router.push({ name: 'admin-template' })

const stats = ref<GoldStats | null>(null)
const statsLoading = ref(false)
const seriesFilter = ref('')

const rows = ref<GoldDataset[]>([])
const total = ref(0)
const listLoading = ref(false)

const filter = reactive({ series: '', status: '', brand: '' })
const query = reactive({ page: 1, size: 50, keyword: '' })

const batchLimit = ref(200)
const detailVisible = ref(false)
const detailTab = ref('diff')
const current = ref<GoldDataset | null>(null)
const parseRowLoading = ref(false)

const statusCards = computed(() => {
  const s = stats.value?.byStatus || ({} as Record<string, number>)
  const total = stats.value?.total ?? 0
  return [
    { key: '', label: '总样本', value: total, hint: '点击展示全部', class: 'all' },
    { key: 'parsed', label: '全部命中', value: s.parsed ?? 0, hint: '✓ 字段全对', class: 'parsed' },
    { key: 'mismatch', label: '不一致', value: s.mismatch ?? 0, hint: '✗ 字段不一致', class: 'mismatch' },
    { key: 'partial', label: '部分命中', value: s.partial ?? 0, hint: '部分命中（缺必填段）', class: 'partial' },
    { key: 'failed', label: '解析失败', value: s.failed ?? 0, hint: '✗ 无模板/正则不命中', class: 'failed' },
    { key: 'pending', label: '待解析', value: s.pending ?? 0, hint: '⏳ 尚未跑过', class: 'pending' }
  ]
})

const filteredSeriesStats = computed(() => {
  const all = stats.value?.bySeries || []
  if (!seriesFilter.value) return all
  const k = seriesFilter.value.toLowerCase()
  return all.filter((r) => (r.series_label || '').toLowerCase().includes(k))
})

/** 待 W3 覆盖的金标数 = pending + failed + mismatch */
const pendingCount = computed(() => {
  const s = stats.value?.byStatus || ({} as Record<string, number>)
  return (s.pending ?? 0) + (s.failed ?? 0) + (s.mismatch ?? 0)
})

/** 粗略估算 W3 会产出多少 draft：按每簇 ~4 条估；上限不超过 pendingCount/2 */
const estimatedTemplateCount = computed(() => {
  const n = pendingCount.value
  if (n <= 0) return 0
  return Math.max(1, Math.min(Math.round(n / 4), Math.floor(n / 2)))
})

const coverageAlertType = computed<'success' | 'info' | 'warning'>(() => {
  if (pendingCount.value === 0) return 'success'
  if (pendingCount.value < 10) return 'info'
  return 'warning'
})

function cov(row: { parsed: number; total: number }) {
  if (!row.total) return 0
  return Math.round((row.parsed / row.total) * 100)
}

function covStatus(row: { parsed: number; total: number }) {
  const c = cov(row)
  if (c >= 80) return 'success'
  if (c >= 40) return 'warning'
  return 'exception'
}

function statusType(s?: string) {
  return (
    {
      parsed: 'success',
      mismatch: 'warning',
      partial: 'warning',
      failed: 'danger',
      pending: 'info'
    } as Record<string, string>
  )[s || ''] || 'info'
}

function statusText(s?: string): string {
  return (
    {
      pending: '待解析',
      parsed: '全部命中',
      partial: '部分命中',
      mismatch: '不一致',
      failed: '解析失败'
    } as Record<string, string>
  )[s || ''] || (s || '-')
}

function diffTagType(k: string) {
  return (
    {
      matched: 'success',
      mismatched: 'danger',
      missingFromParse: 'warning',
      extraFromParse: 'info'
    } as Record<string, string>
  )[k] || ''
}

function diffKindText(k: string): string {
  return (
    {
      matched: '一致',
      mismatched: '不一致',
      missingFromParse: '解析缺失',
      extraFromParse: '解析多出'
    } as Record<string, string>
  )[k] || k
}

const diffRows = computed(() => {
  if (!current.value?.parseDiffJson) return []
  let obj: Record<string, unknown>
  try {
    obj = JSON.parse(current.value.parseDiffJson)
  } catch {
    return []
  }
  const out: Array<{ slot: string; gold?: string; parsed?: string; kind: string }> = []
  const push = (kind: string, arr: unknown) => {
    if (!Array.isArray(arr)) return
    for (const r of arr as Array<Record<string, unknown>>) {
      out.push({
        slot: String(r.slot ?? ''),
        gold: r.gold == null ? '-' : String(r.gold),
        parsed: r.parsed == null ? '-' : String(r.parsed),
        kind
      })
    }
  }
  push('matched', obj.matched)
  push('mismatched', obj.mismatched)
  push('missingFromParse', obj.missingFromParse)
  push('extraFromParse', obj.extraFromParse)
  return out
})

function formatJson(s?: string) {
  if (!s) return ''
  try {
    return JSON.stringify(JSON.parse(s), null, 2)
  } catch {
    return s
  }
}

async function loadStats() {
  statsLoading.value = true
  try {
    const r = await goldApi.stats()
    stats.value = r.data!
  } finally {
    statsLoading.value = false
  }
}

async function reloadList() {
  listLoading.value = true
  try {
    const r = await goldApi.page({
      page: query.page,
      size: query.size,
      keyword: query.keyword,
      series: filter.series,
      status: filter.status,
      brand: filter.brand
    })
    rows.value = r.data!.records
    total.value = r.data!.total
  } finally {
    listLoading.value = false
  }
}

function reloadAll() {
  loadStats()
  reloadList()
}

function onSeriesClick(row: { series_label: string }) {
  filter.series = filter.series === row.series_label ? '' : row.series_label
  query.page = 1
  reloadList()
}

function onStatusFilter(key: string) {
  filter.status = filter.status === key ? '' : key
  query.page = 1
  reloadList()
}

async function parseOne(row: GoldDataset) {
  if (!row.id) return
  await goldApi.parseOne(row.id)
  ElMessage.success(`Row #${row.rowNo} 已解析`)
  reloadAll()
}

async function parseCurrent() {
  if (!current.value?.id) return
  parseRowLoading.value = true
  try {
    await goldApi.parseOne(current.value.id)
    const r = await goldApi.get(current.value.id)
    current.value = r.data!
    ElMessage.success('已重新解析')
    loadStats()
  } finally {
    parseRowLoading.value = false
  }
}

async function openDetail(row: GoldDataset) {
  if (!row.id) return
  const r = await goldApi.get(row.id)
  current.value = r.data!
  detailTab.value = 'diff'
  detailVisible.value = true
}

async function onBatch(cmd: string) {
  const status = cmd === 'all' ? '' : cmd
  const t0 = Date.now()
  ElMessage.info(`开始批量解析（${status || '全部'}，limit=${batchLimit.value}）…`)
  const r = await goldApi.runBatch({ status, limit: batchLimit.value })
  const s = r.data!
  ElMessage.success(
    `完成 · 处理 ${s.total} | parsed ${s.parsed} | mismatch ${s.mismatch} | partial ${s.partial} | failed ${s.failed} | ${s.costMs}ms（前端耗时 ${Date.now() - t0}ms）`
  )
  reloadAll()
}

// ============================ 批量上传金标 ============================
const uploadVisible = ref(false)
const uploadFile = ref<File | null>(null)
const uploadFileList = ref<UploadFiles>([])
const uploadReport = ref<GoldImportReport | null>(null)
const uploading = ref(false)
const templateDownloading = ref(false)

async function onDownloadTemplate() {
  templateDownloading.value = true
  try {
    await goldApi.downloadTemplate()
  } catch (ex) {
    ElMessage.error('模板下载失败：' + ((ex as Error).message || ''))
  } finally {
    templateDownloading.value = false
  }
}

function openUpload() {
  uploadVisible.value = true
  uploadFile.value = null
  uploadFileList.value = []
  uploadReport.value = null
}

function onPickFile(file: UploadFile, files: UploadFiles) {
  uploadFile.value = (file.raw as File) ?? null
  uploadFileList.value = files
  uploadReport.value = null
}

async function onUploadSubmit() {
  if (!uploadFile.value) {
    ElMessage.warning('请先选择 Excel 文件 (.xlsx)')
    return
  }
  const name = uploadFile.value.name.toLowerCase()
  if (!name.endsWith('.xlsx') && !name.endsWith('.xls')) {
    ElMessage.warning('仅支持 .xlsx / .xls 文件')
    return
  }
  uploading.value = true
  try {
    const r = await goldApi.upload(uploadFile.value)
    const report = r.data
    uploadReport.value = report ?? null
    if (!report) return

    if (report.imported > 0) {
      ElNotification({
        title: `📥 上传完成`,
        type: 'success',
        message: `新入库 ${report.imported} 行；重复跳过 ${report.skipped}；失败 ${report.failed}`
      })
      // 刷新列表立即可见
      await reloadAll()
      // 询问是否立即触发一键自动建模
      try {
        await ElMessageBox.confirm(
          `已新入库 ${report.imported} 行金标。是否立即触发 W3 一键自动建模，自动产出 draft 模板？`,
          '🤖 立即建模？',
          {
            confirmButtonText: '立即建模',
            cancelButtonText: '稍后再说',
            type: 'success'
          }
        )
      } catch {
        return
      }
      uploadVisible.value = false
      await runInductionAndJump()
    } else if (report.failed > 0) {
      ElMessage.warning(`没有新行入库；${report.failed} 行校验失败，请查看错误明细`)
    } else {
      ElMessage.info(`没有新行入库；${report.skipped} 行重复（model_code 已存在）`)
    }
  } catch (ex) {
    ElMessage.error('上传失败：' + ((ex as Error).message || '未知错误'))
  } finally {
    uploading.value = false
  }
}

const inductionRunning = ref(false)

/** 触发 W3 + 跳转到模板列表筛 draft。 */
async function runInductionAndJump() {
  if (inductionRunning.value) {
    ElMessage.warning('已有一次自动建模正在进行，请等待完成')
    return
  }
  inductionRunning.value = true
  ElMessage.info('正在触发 W3 自动建模…')
  try {
    const r = await inductionApi.run(true, false)
    const d = r.data!
    ElNotification({
      title: `🤖 自动建模完成 (job=${d.jobCode})`,
      type: 'success',
      duration: 0,
      message: `共聚 ${d.clustersFound} 个簇，候选 ${d.candidatesGenerated} 个，新入 draft ${d.candidatesDrafted} 个，跳过 ${d.candidatesSkipped} 个（重复 templateCode 跳过）。请到「模板管理」筛 source=msa & status=draft 审核激活；激活后跑批才会真正覆盖那些金标行。`
    })
    router.push({ name: 'admin-template', query: { source: 'msa', status: 'draft' } })
  } catch (ex) {
    ElMessage.error('自动建模失败：' + ((ex as Error).message || '未知错误'))
  } finally {
    inductionRunning.value = false
  }
}

onMounted(reloadAll)
</script>

<style scoped lang="scss">
.admin-page {
  padding: 16px 20px;
}
.warn-banner {
  margin-bottom: 12px;
  font-size: 14px;
  :deep(.el-alert__title) {
    font-size: 14px;
    font-weight: 600;
  }
}
.metric-card {
  cursor: pointer;
  margin-bottom: 8px;
  border-left: 3px solid #dcdfe6;
  &.parsed   { border-left-color: #67c23a; }
  &.mismatch { border-left-color: #e6a23c; }
  &.partial  { border-left-color: #e6a23c; }
  &.failed   { border-left-color: #f56c6c; }
  &.pending  { border-left-color: #909399; }
  &:hover { transform: translateY(-1px); }
}
.metric-value {
  font-size: 24px;
  font-weight: 700;
  color: #303133;
  margin-top: 4px;
}
.hint {
  font-size: 11px;
  margin-top: 4px;
}
.toolbar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  margin-bottom: 12px;
}
.pager {
  margin-top: 12px;
  display: flex;
  justify-content: flex-end;
}
.left-card {
  min-height: 400px;
}
.cov-text {
  margin-left: 6px;
  font-size: 11px;
  color: #909399;
}
.filter-tag {
  margin-left: 8px;
  font-size: 12px;
  color: #67c23a;
}
.json-block {
  background: #f5f7fa;
  padding: 10px;
  border-radius: 4px;
  max-height: 400px;
  overflow: auto;
  font-size: 12px;
  font-family: ui-monospace, Menlo, Consolas, monospace;
  white-space: pre-wrap;
  word-break: break-all;
}
.upload-header-actions {
  display: flex;
  align-items: center;
  gap: 10px;
}
.upload-tip {
  font-size: 12px;
  line-height: 1.7;
  margin-top: 8px;
  code {
    background: #f0f2f5;
    padding: 1px 4px;
    border-radius: 2px;
    font-size: 11.5px;
  }
}
.coverage-alert {
  margin-top: 10px;
}
.upload-report {
  margin-top: 12px;
  padding: 10px;
  background: #f5f7fa;
  border-radius: 4px;
  &.has-failed {
    background: #fef0f0;
  }
}
.error-list {
  font-size: 12px;
  margin: 0;
  padding-left: 18px;
  max-height: 240px;
  overflow: auto;
  li {
    line-height: 1.7;
  }
}
</style>
