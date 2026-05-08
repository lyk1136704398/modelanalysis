<template>
  <div class="page-container parse-page">
    <el-row :gutter="16">
      <!-- 左：输入区 -->
      <el-col :xs="24" :md="10" :lg="8">
        <el-card shadow="never">
          <template #header>
            <div class="flex-row">
              <span class="flex-grow">🔮 单条解析</span>
              <el-tag size="small" type="info" class="mono">POST /api/parse</el-tag>
            </div>
          </template>
          <el-form label-position="top" @submit.prevent>
            <el-form-item label="型号原文">
              <el-input
                v-model="form.raw"
                type="textarea"
                :rows="3"
                placeholder="例如：iC65N C16 1P 或 NM1-630S/3300"
                clearable
                @keyup.ctrl.enter="onSubmit"
              />
            </el-form-item>
            <el-row :gutter="8">
              <el-col :span="12">
                <el-form-item label="品牌提示（可选）">
                  <el-input v-model="form.hintBrand" placeholder="例：schneider / chint" />
                </el-form-item>
              </el-col>
              <el-col :span="12">
                <el-form-item label="系列提示（可选）">
                  <el-input v-model="form.hintSeries" placeholder="例：iC65 / NM1" />
                </el-form-item>
              </el-col>
            </el-row>
            <el-form-item>
              <el-checkbox v-model="form.trace">显示规范化全过程轨迹</el-checkbox>
            </el-form-item>
            <div class="flex-row" style="gap: 8px">
              <el-button type="primary" :loading="loading" @click="onSubmit">解析（Ctrl+Enter）</el-button>
              <el-button @click="onReset">重置</el-button>
            </div>
          </el-form>

          <el-divider content-position="left">📚 示例</el-divider>
          <div class="examples">
            <el-tag
              v-for="ex in examples"
              :key="ex"
              class="example-tag"
              type="primary"
              effect="plain"
              @click="useExample(ex)"
            >
              {{ ex }}
            </el-tag>
          </div>

          <el-divider content-position="left">🕒 历史（本机）</el-divider>
          <div v-if="history.length === 0" class="text-muted" style="font-size: 12px">暂无历史</div>
          <div v-else class="examples">
            <el-tag
              v-for="(h, idx) in history"
              :key="idx"
              class="example-tag"
              effect="plain"
              type="info"
              @click="useExample(h)"
            >
              {{ h }}
            </el-tag>
          </div>
        </el-card>
      </el-col>

      <!-- 右：结果区 -->
      <el-col :xs="24" :md="14" :lg="16">
        <el-card shadow="never">
          <template #header>
            <div class="flex-row">
              <span class="flex-grow">🎯 解析结果</span>
              <el-tag v-if="resp" size="small" type="success">{{ resp.totalMs }} ms</el-tag>
            </div>
          </template>

          <el-empty v-if="!resp && !errorMsg" description="提交一条原文开始解析" />

          <el-alert
            v-if="errorMsg"
            type="error"
            :title="errorMsg"
            :closable="false"
            show-icon
          />

          <template v-if="resp">
            <el-descriptions :column="3" border size="small" class="meta-block">
              <el-descriptions-item label="原文">
                <span class="mono">{{ resp.raw }}</span>
              </el-descriptions-item>
              <el-descriptions-item label="规范化后">
                <span class="mono">{{ resp.normalized }}</span>
              </el-descriptions-item>
              <el-descriptions-item label="召回通道">
                <el-tag :type="channelTagType(resp.channel)" size="small">{{ channelText(resp.channel) }}</el-tag>
              </el-descriptions-item>
              <el-descriptions-item label="模板">
                <span class="mono">{{ resp.templateCode }}</span>
              </el-descriptions-item>
              <el-descriptions-item label="品牌 / 系列">
                {{ resp.brandCode }} / {{ resp.seriesCode }}
              </el-descriptions-item>
              <el-descriptions-item label="设备类型">
                {{ resp.deviceTypeCode }}
              </el-descriptions-item>
            </el-descriptions>

            <!-- LLM 兜底命中提醒 -->
            <el-alert
              v-if="resp.channel === 'llm'"
              type="warning"
              :closable="false"
              show-icon
              class="llm-banner"
              title="🤖 本次结果由 LLM 兜底产出 · 需人工复核"
              description="字典模板未命中或正则失败，下方段位为大模型抽取（不是字典匹配）。每段的 confidence 为 AI 自评分数，不代表正确性，请对照金标核对。"
            />

            <!-- 金标对比区（无论哪种 channel，只要 raw 在金标集存在） -->
            <el-card v-if="resp.goldReference" shadow="never" class="gold-card">
              <template #header>
                <div class="gold-header">
                  <span>📚 金标对比（gold #{{ resp.goldReference.id }}<span v-if="resp.goldReference.sourceFile"> · {{ resp.goldReference.sourceFile }}#{{ resp.goldReference.rowNo }}</span>）</span>
                  <el-tag
                    :type="goldDiffSummary.mismatchCount > 0 ? 'danger' : 'success'"
                    size="small"
                  >
                    {{ goldDiffSummary.matchCount }}/{{ goldDiffSummary.total }} 字段一致
                    <template v-if="goldDiffSummary.mismatchCount > 0">
                      · {{ goldDiffSummary.mismatchCount }} 项不符
                    </template>
                  </el-tag>
                </div>
              </template>
              <el-table :data="goldDiffRows" size="small" border stripe>
                <el-table-column prop="slotLabel" label="字段" width="140" />
                <el-table-column prop="goldValue" label="金标值" min-width="120" class-name="mono" />
                <el-table-column prop="parsedValue" label="本次抽取" min-width="120" class-name="mono" />
                <el-table-column label="结果" width="110" align="center">
                  <template #default="{ row }">
                    <el-tag :type="row.verdict.type" size="small">{{ row.verdict.text }}</el-tag>
                  </template>
                </el-table-column>
              </el-table>
              <div v-if="resp.channel === 'llm' && goldDiffSummary.mismatchCount > 0" class="gold-hint">
                ⚠️ LLM 结果与金标不一致：说明该型号尚未被 W3 自动建模覆盖。建议在「金标看板」把 <b>{{ resp.raw }}</b>
                行的 parseStatus 保持 pending，触发一键自动建模后再测。
              </div>
            </el-card>

            <!-- partial 模式询问 -->
            <el-alert
              v-if="resp.missingSlots && resp.missingSlots.length > 0"
              type="warning"
              :closable="false"
              show-icon
              class="partial-block"
            >
              <template #title>
                ⚠️ 必填段位缺失：{{ resp.missingSlots.join(', ') }}
              </template>
              <ul>
                <li v-for="q in resp.suggestedQuestions" :key="q">{{ q }}</li>
              </ul>
            </el-alert>

            <h4 class="section-title">🧱 段位分解</h4>
            <el-row :gutter="12">
              <el-col
                v-for="seg in resp.segments"
                :key="seg.name"
                :xs="24"
                :sm="12"
                :md="8"
                :lg="6"
              >
                <el-card
                  shadow="hover"
                  class="seg-card"
                  :class="segClass(seg)"
                >
                  <div class="seg-name">
                    {{ slotLabel(seg.name) }}
                    <span class="seg-name-en mono">{{ seg.name }}</span>
                    <el-tag v-if="resp.channel === 'llm'" size="small" type="warning" effect="dark" class="seg-ai-tag">
                      🤖 AI 抽取
                    </el-tag>
                    <el-tag v-if="goldMatchTag(seg)" :type="goldMatchTag(seg)!.type" size="small" class="seg-gold-tag">
                      {{ goldMatchTag(seg)!.text }}
                    </el-tag>
                  </div>
                  <div class="seg-value mono">{{ seg.value }}</div>
                  <div class="seg-meta">
                    <el-tag size="small" type="info" class="mono">原文：{{ seg.raw }}</el-tag>
                    <el-tag v-if="seg.unit" size="small" effect="plain">单位：{{ seg.unit }}</el-tag>
                    <el-tag v-if="seg.numericValue !== undefined && seg.numericValue !== null" size="small" effect="plain">
                      数值：{{ seg.numericValue }}
                    </el-tag>
                    <el-tag v-if="seg.tableName" size="small" effect="plain" type="warning" class="mono">
                      查表：{{ seg.tableName }}
                    </el-tag>
                  </div>
                  <el-progress
                    v-if="seg.confidence !== undefined && seg.confidence !== null"
                    :percentage="Math.round(Number(seg.confidence) * 100)"
                    :status="progressStatus(seg)"
                    :stroke-width="6"
                    :show-text="true"
                    :format="(p: number) => confidenceLabel(p)"
                    class="seg-conf"
                  />
                </el-card>
              </el-col>
            </el-row>

            <!-- 规范化轨迹 -->
            <template v-if="resp.traces && resp.traces.length > 0">
              <el-divider content-position="left">🛠️ L1 规范化轨迹（6 个阶段）</el-divider>
              <el-timeline>
                <el-timeline-item
                  v-for="(tr, idx) in resp.traces"
                  :key="idx"
                  :type="phaseColor(tr.phase)"
                  :timestamp="`${phaseText(tr.phase)} · ${tr.costMs ?? 0} ms`"
                  placement="top"
                >
                  <el-card shadow="never" class="trace-card">
                    <div class="trace-row">
                      <span class="trace-label">处理前</span>
                      <span class="mono trace-text">{{ tr.before }}</span>
                    </div>
                    <div class="trace-row">
                      <span class="trace-label">处理后</span>
                      <span class="mono trace-text" :class="tr.before !== tr.after ? 'diff' : ''">
                        {{ tr.after }}
                      </span>
                    </div>
                    <div v-if="tr.hitRules && tr.hitRules.length > 0" class="trace-row">
                      <span class="trace-label">命中规则</span>
                      <el-tag
                        v-for="r in tr.hitRules"
                        :key="r"
                        size="small"
                        effect="plain"
                        class="trace-tag mono"
                      >
                        {{ r }}
                      </el-tag>
                    </div>
                  </el-card>
                </el-timeline-item>
              </el-timeline>
            </template>

            <!-- 原始 JSON -->

            <el-divider content-position="left">📦 后端原始响应</el-divider>
            <el-collapse>
              <el-collapse-item title="点击展开 JSON" name="json">
                <pre class="raw-json mono">{{ formattedJson }}</pre>
              </el-collapse-item>
            </el-collapse>
          </template>
        </el-card>
      </el-col>
    </el-row>
  </div>
</template>

<script setup lang="ts">
import { computed, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { apiParse, type ParseResponse, type Segment } from '@/api/parse'

type TagVariant = 'success' | 'info' | 'warning' | 'primary' | 'danger'

const HISTORY_KEY = 'ma:parse:history'

const form = reactive({
  raw: 'iC65N C16 1P',
  hintBrand: '',
  hintSeries: '',
  trace: true
})

const loading = ref(false)
const resp = ref<ParseResponse | null>(null)
const errorMsg = ref('')
const history = ref<string[]>(loadHistory())

const examples = [
  'iC65N C16 1P',
  'iC65H D32 3P',
  'iC65L B6 2P',
  'NM1-630S/3300',
  'NM1-100H/3300',
  'NM1-250L/4300'
]

const formattedJson = computed(() => (resp.value ? JSON.stringify(resp.value, null, 2) : ''))

function loadHistory(): string[] {
  try {
    return JSON.parse(localStorage.getItem(HISTORY_KEY) || '[]') as string[]
  } catch {
    return []
  }
}

function pushHistory(raw: string) {
  const list = [raw, ...history.value.filter((x) => x !== raw)].slice(0, 10)
  history.value = list
  localStorage.setItem(HISTORY_KEY, JSON.stringify(list))
}

function useExample(s: string) {
  form.raw = s
  onSubmit()
}

function onReset() {
  form.raw = ''
  form.hintBrand = ''
  form.hintSeries = ''
  resp.value = null
  errorMsg.value = ''
}

async function onSubmit() {
  if (!form.raw.trim()) {
    ElMessage.warning('请输入型号原文')
    return
  }
  loading.value = true
  errorMsg.value = ''
  try {
    const r = await apiParse({
      raw: form.raw.trim(),
      trace: form.trace,
      hintBrand: form.hintBrand.trim() || undefined,
      hintSeries: form.hintSeries.trim() || undefined
    })
    resp.value = r.data!
    pushHistory(form.raw.trim())
    ElMessage.success('解析完成')
  } catch (e: unknown) {
    const err = e as { code?: number; message?: string }
    if (err && err.code) {
      errorMsg.value = `[${err.code}] ${err.message || '解析失败'}`
    } else {
      errorMsg.value = '解析失败'
    }
    resp.value = null
  } finally {
    loading.value = false
  }
}

const PHASE_COLORS: Record<string, string> = {
  charset: 'primary',
  confusable: 'success',
  separator: 'warning',
  noise: 'danger',
  segment: 'info',
  did_you_mean: 'primary'
}

const PHASE_LABELS: Record<string, string> = {
  charset: '字符集规范化',
  confusable: '易混淆字符',
  separator: '分隔符',
  noise: '噪声过滤',
  segment: '分段处理',
  did_you_mean: '纠错建议'
}

const SLOT_LABELS: Record<string, string> = {
  series: '系列',
  brand: '品牌',
  device_type: '设备类型',
  pole: '极数',
  pole_num: '极数',
  current: '额定电流',
  voltage: '额定电压',
  breaking: '分断能力',
  breaking_capacity: '分断能力',
  frame_current: '壳架电流',
  frame: '壳架',
  curve: '脱扣曲线',
  trip_curve: '脱扣曲线',
  trip: '脱扣代码',
  class: '等级',
  rcd_pole: '漏保极数',
  rcd_poles: '漏保极数'
}

const CHANNEL_LABELS: Record<string, string> = {
  dict: '字典召回',
  vector: '向量召回',
  llm: '大模型兜底'
}

function phaseColor(phase: string): string {
  return PHASE_COLORS[phase] || 'primary'
}

function phaseText(phase: string): string {
  return PHASE_LABELS[phase] || phase
}

function slotLabel(name: string): string {
  return SLOT_LABELS[name] || name
}

function channelText(c?: string): string {
  return c ? (CHANNEL_LABELS[c] || c) : '-'
}

function channelTagType(c?: string): TagVariant {
  if (c === 'llm') return 'warning'
  if (c === 'vector' || c === 'fuzzy') return 'info'
  return 'success'
}

// ========== 段位卡片视觉：LLM 通道单独降级样式 ==========
function segClass(seg: Segment): string {
  if (resp.value?.channel === 'llm') return 'seg-llm'
  return seg.matched ? 'seg-matched' : 'seg-unmatched'
}

function progressStatus(seg: Segment): '' | 'success' | 'warning' | 'exception' {
  if (resp.value?.channel === 'llm') return 'warning'
  return seg.matched ? 'success' : 'warning'
}

function confidenceLabel(p: number): string {
  return resp.value?.channel === 'llm' ? `AI 自评 ${p}%` : `${p}%`
}

// ========== 金标对比 ==========
/** 返回当前 seg 与金标的匹配情况（供段位卡片右上角显示小徽标） */
function goldMatchTag(seg: Segment): { type: TagVariant; text: string } | null {
  const g = resp.value?.goldReference
  if (!g) return null
  const goldVal = g.slots?.[seg.name]
  if (goldVal == null || goldVal === '') return null
  if (normValue(goldVal) === normValue(seg.value)) {
    return { type: 'success', text: '✓ 与金标一致' }
  }
  return { type: 'danger', text: `≠ 金标 ${goldVal}` }
}

function normValue(s?: string | null): string {
  return (s ?? '').toString().trim().toUpperCase().replace(/\s+/g, '')
}

/** 金标对比明细表数据：按金标字段遍历，联表找本次 segments。 */
const goldDiffRows = computed(() => {
  const g = resp.value?.goldReference
  if (!g) return []
  const segs = resp.value?.segments ?? []
  const segMap = new Map(segs.map((s) => [s.name, s.value]))
  const rows: Array<{
    slot: string
    slotLabel: string
    goldValue: string
    parsedValue: string
    verdict: { type: TagVariant; text: string }
  }> = []
  for (const [slot, goldValue] of Object.entries(g.slots ?? {})) {
    if (!goldValue) continue
    const parsedValue = segMap.get(slot) ?? '-'
    const verdict =
      parsedValue === '-'
        ? ({ type: 'info', text: '未抽取' } as const)
        : normValue(goldValue) === normValue(parsedValue)
          ? ({ type: 'success', text: '一致' } as const)
          : ({ type: 'danger', text: '不符' } as const)
    rows.push({
      slot,
      slotLabel: slotLabel(slot),
      goldValue,
      parsedValue,
      verdict
    })
  }
  return rows
})

const goldDiffSummary = computed(() => {
  const rows = goldDiffRows.value
  const matchCount = rows.filter((r) => r.verdict.text === '一致').length
  const mismatchCount = rows.filter((r) => r.verdict.text === '不符').length
  return { total: rows.length, matchCount, mismatchCount }
})
</script>

<style scoped lang="scss">
.parse-page {
  padding: 16px 20px;
}
.examples {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}
.example-tag {
  cursor: pointer;
  user-select: none;
}
.meta-block {
  margin-bottom: 16px;
}
.section-title {
  margin: 16px 0 10px;
  font-size: 14px;
  color: #606266;
  font-weight: 600;
}
.seg-card {
  margin-bottom: 12px;
  transition: transform 0.15s;
  &:hover {
    transform: translateY(-1px);
  }
}
.seg-matched :deep(.el-card__body) {
  background: #f0f9eb;
}
.seg-unmatched :deep(.el-card__body) {
  background: #fdf6ec;
}
.seg-name {
  font-size: 13px;
  color: #303133;
  font-weight: 600;
  display: flex;
  align-items: baseline;
  gap: 6px;
}
.seg-name-en {
  font-size: 11px;
  color: #909399;
  font-weight: 400;
  letter-spacing: 0.5px;
  text-transform: lowercase;
}
.seg-value {
  font-size: 22px;
  font-weight: 700;
  color: #303133;
  margin: 4px 0 8px;
  word-break: break-all;
}
.seg-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
  margin-bottom: 8px;
}
.seg-conf {
  margin-top: 6px;
}
.partial-block {
  margin: 12px 0;
}
.llm-banner {
  margin: 12px 0;
}
.seg-card.seg-llm {
  border: 1px dashed #e6a23c;
  background: #fdf6ec;
}
.seg-ai-tag {
  margin-left: 6px;
}
.seg-gold-tag {
  margin-left: 6px;
  max-width: 160px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.gold-card {
  margin: 12px 0;
  border: 1px solid #67c23a33;
  background: #f0f9ff;
}
.gold-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  font-weight: 600;
}
.gold-hint {
  margin-top: 10px;
  padding: 8px 12px;
  background: #fdf6ec;
  border-radius: 4px;
  font-size: 13px;
  color: #b88230;
}
.trace-card {
  background: #fafafa;
}
.trace-row {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  margin-bottom: 4px;
  flex-wrap: wrap;
}
.trace-label {
  font-size: 12px;
  color: #909399;
  width: 80px;
  flex-shrink: 0;
}
.trace-text {
  word-break: break-all;
  flex: 1;
  font-size: 13px;
}
.trace-text.diff {
  color: #67c23a;
  font-weight: 600;
}
.trace-tag {
  margin-right: 4px;
}
.raw-json {
  background: #1f2329;
  color: #d4d4d4;
  padding: 12px;
  border-radius: 4px;
  font-size: 12px;
  line-height: 1.6;
  max-height: 400px;
  overflow: auto;
  margin: 0;
}
</style>
