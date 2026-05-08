<template>
  <div class="page-container admin-page">
    <!-- 顶部：配置 + 试调 -->
    <el-row :gutter="12">
      <el-col :xs="24" :md="14">
        <el-card shadow="never">
          <template #header>
            <div class="flex-row">
              <span class="flex-grow">⚙️ LLM 兜底配置</span>
              <el-tag v-if="config?.apiKeyAvailable" type="success" size="small">apiKey 已配置</el-tag>
              <el-tag v-else type="danger" size="small">apiKey 缺失</el-tag>
              <el-tag :type="config?.fallback.enabled ? 'success' : 'info'" size="small">
                {{ config?.fallback.enabled ? '已启用' : '未启用' }}
              </el-tag>
            </div>
          </template>
          <el-descriptions v-if="config" :column="3" border size="small">
            <el-descriptions-item label="provider">{{ config.provider }}</el-descriptions-item>
            <el-descriptions-item label="parseModel">{{ config.parseModel }}</el-descriptions-item>
            <el-descriptions-item label="timeout">{{ config.timeoutMs }} ms</el-descriptions-item>
            <el-descriptions-item label="max-retries">{{ config.maxRetries }}</el-descriptions-item>
            <el-descriptions-item label="min-confidence">{{ config.fallback.minConfidence }}</el-descriptions-item>
            <el-descriptions-item label="候选模板上限">{{ config.fallback.maxCandidateTemplates }}</el-descriptions-item>
            <el-descriptions-item label="写 outlier">
              <el-tag size="small" :type="config.fallback.writeOutlier ? 'success' : 'info'">
                {{ config.fallback.writeOutlier ? '是' : '否' }}
              </el-tag>
            </el-descriptions-item>
            <el-descriptions-item label="异步落日志">
              <el-tag size="small" :type="config.fallback.asyncLog ? 'warning' : 'info'">
                {{ config.fallback.asyncLog ? '异步' : '同步' }}
              </el-tag>
            </el-descriptions-item>
            <el-descriptions-item label="缓存 TTL">{{ config.fallback.cacheTtlSeconds }} s</el-descriptions-item>
          </el-descriptions>
          <el-skeleton v-else :rows="3" />
        </el-card>
      </el-col>
      <el-col :xs="24" :md="10">
        <el-card shadow="never">
          <template #header>
            <div class="flex-row">
              <span class="flex-grow">🧪 在线试调（dry-run）</span>
            </div>
          </template>
          <el-form :model="dryForm" label-width="86px" size="small">
            <el-form-item label="原始输入">
              <el-input v-model="dryForm.raw" placeholder="输入想测试的产品型号" />
            </el-form-item>
            <el-form-item label="品牌提示">
              <el-input v-model="dryForm.hintBrand" placeholder="可选" />
            </el-form-item>
            <el-form-item label="系列提示">
              <el-input v-model="dryForm.hintSeries" placeholder="可选" />
            </el-form-item>
            <el-form-item>
              <el-button type="primary" :icon="IconMagicStick" :loading="dryRunning" @click="onDryRun">
                立即调用 LLM
              </el-button>
              <el-button @click="onClearDry">清空</el-button>
            </el-form-item>
          </el-form>
          <div v-if="dryResult" class="dry-result">
            <el-tag :type="dryResultType" size="default">{{ dryResult.action }}</el-tag>
            <span class="text-muted dry-meta">
              · confidence={{ dryResult.confidence?.toFixed(2) ?? '-' }} ·
              latency={{ dryResult.llmLatencyMs ?? '-' }} ms ·
              total={{ dryResult.totalMs ?? '-' }} ms
            </span>
            <pre v-if="dryResult.segments?.length" class="json-block">{{ JSON.stringify(dryResult.segments, null, 2) }}</pre>
            <el-alert
              v-if="dryResult.action === 'ASK_USER' && dryResult.question"
              type="warning"
              :closable="false"
              :title="`需要追问：${dryResult.question}`"
            />
            <el-alert
              v-if="dryResult.action === 'DISABLED' || dryResult.errMessage"
              type="error"
              :closable="false"
              :title="dryResult.errMessage || '兜底已禁用'"
            />
          </div>
        </el-card>
      </el-col>
    </el-row>

    <!-- 中部：tabs 切日志 / outlier -->
    <el-card shadow="never" style="margin-top: 12px">
      <el-tabs v-model="tab">
        <el-tab-pane label="📞 LLM 调用日志" name="calls">
          <div class="toolbar">
            <el-input
              v-model="callsQuery.keyword"
              placeholder="搜 prompt / response"
              clearable
              style="width: 240px"
              @keyup.enter="reloadCalls"
              @clear="reloadCalls"
            />
            <el-select v-model="callsQuery.status" placeholder="状态" clearable style="width: 120px" @change="reloadCalls">
              <el-option label="ok" value="ok" />
              <el-option label="fail" value="fail" />
              <el-option label="timeout" value="timeout" />
            </el-select>
            <el-input
              v-model="callsQuery.purpose"
              placeholder="purpose"
              clearable
              style="width: 160px"
              @keyup.enter="reloadCalls"
              @clear="reloadCalls"
            />
            <el-button :icon="IconRefresh" @click="reloadCalls">刷新</el-button>
            <span v-if="callStats" class="stat-pill">
              <el-tag v-for="s in callStats" :key="String(s.status)" :type="s.status === 'ok' ? 'success' : 'danger'" size="small">
                {{ s.status }} {{ s.cnt }} · in {{ s.in_tokens }} / out {{ s.out_tokens }}
              </el-tag>
            </span>
          </div>

          <el-table
            :data="calls"
            v-loading="callsLoading"
            border
            stripe
            size="small"
            highlight-current-row
            @row-click="openCallDetail"
          >
            <el-table-column prop="id" label="#" width="70" />
            <el-table-column prop="purpose" label="purpose" width="130" class-name="mono" />
            <el-table-column prop="model" label="model" width="110" class-name="mono" />
            <el-table-column label="状态" width="80">
              <template #default="{ row }">
                <el-tag :type="row.status === 'ok' ? 'success' : 'danger'" size="small">{{ row.status }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column label="tokens" width="120">
              <template #default="{ row }">
                <span class="mono">in {{ row.inputTokens }} / out {{ row.outputTokens }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="latencyMs" label="延迟(ms)" width="90" align="right" class-name="mono" />
            <el-table-column prop="promptExcerpt" label="prompt 摘要" min-width="240" show-overflow-tooltip class-name="mono" />
            <el-table-column prop="createdAt" label="时间" width="170" />
          </el-table>

          <div class="pager">
            <el-pagination
              v-model:current-page="callsQuery.page"
              v-model:page-size="callsQuery.size"
              :total="callsTotal"
              :page-sizes="[20, 50, 100]"
              background
              layout="total, sizes, prev, pager, next"
              @current-change="reloadCalls"
              @size-change="reloadCalls"
            />
          </div>
        </el-tab-pane>

        <el-tab-pane label="❗ 异常样本（outlier）" name="outlier">
          <div class="toolbar">
            <el-input
              v-model="outlierQuery.keyword"
              placeholder="搜 raw"
              clearable
              style="width: 240px"
              @keyup.enter="reloadOutlier"
              @clear="reloadOutlier"
            />
            <el-select v-model="outlierQuery.status" placeholder="状态" style="width: 120px" @change="reloadOutlier">
              <el-option label="待处理" value="pending" />
              <el-option label="已处理" value="reviewed" />
              <el-option label="已丢弃" value="dropped" />
              <el-option label="已修复" value="repaired" />
              <el-option label="全部" value="all" />
            </el-select>
            <el-select
              v-model="outlierQuery.reason"
              placeholder="reason"
              clearable
              style="width: 160px"
              @change="reloadOutlier"
            >
              <el-option label="llm_unknown" value="llm_unknown" />
              <el-option label="llm_ask_user" value="llm_ask_user" />
              <el-option label="llm_fail" value="llm_fail" />
            </el-select>
            <el-button :icon="IconRefresh" @click="reloadOutlier">刷新</el-button>
            <span v-if="outlierStats?.length" class="stat-pill">
              <el-tag v-for="s in outlierStats" :key="String(s.reason)" type="warning" size="small">
                {{ s.reason }} {{ s.cnt }}
              </el-tag>
            </span>
          </div>

          <el-table
            :data="outliers"
            v-loading="outlierLoading"
            border
            stripe
            size="small"
          >
            <el-table-column prop="id" label="#" width="70" />
            <el-table-column prop="raw" label="原始输入" min-width="220" class-name="mono" show-overflow-tooltip />
            <el-table-column prop="reason" label="reason" width="140" class-name="mono" />
            <el-table-column label="状态" width="100">
              <template #default="{ row }">
                <el-tag :type="outlierTagType(row.status)" size="small">{{ row.status }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="detail" label="detail" min-width="240" show-overflow-tooltip class-name="mono" />
            <el-table-column prop="createdAt" label="时间" width="170" />
          </el-table>

          <div class="pager">
            <el-pagination
              v-model:current-page="outlierQuery.page"
              v-model:page-size="outlierQuery.size"
              :total="outlierTotal"
              :page-sizes="[20, 50, 100]"
              background
              layout="total, sizes, prev, pager, next"
              @current-change="reloadOutlier"
              @size-change="reloadOutlier"
            />
          </div>
        </el-tab-pane>
      </el-tabs>
    </el-card>

    <!-- 调用日志详情 -->
    <el-dialog v-model="callDetailVisible" title="📞 LLM 调用详情" width="900px" top="6vh">
      <div v-if="callDetail">
        <el-descriptions :column="3" border size="small">
          <el-descriptions-item label="ID">{{ callDetail.id }}</el-descriptions-item>
          <el-descriptions-item label="purpose">{{ callDetail.purpose }}</el-descriptions-item>
          <el-descriptions-item label="model">{{ callDetail.model }}</el-descriptions-item>
          <el-descriptions-item label="status">{{ callDetail.status }}</el-descriptions-item>
          <el-descriptions-item label="latency(ms)">{{ callDetail.latencyMs }}</el-descriptions-item>
          <el-descriptions-item label="tokens">in {{ callDetail.inputTokens }} / out {{ callDetail.outputTokens }}</el-descriptions-item>
          <el-descriptions-item label="trace">
            <span class="mono">{{ callDetail.traceId || '-' }}</span>
          </el-descriptions-item>
          <el-descriptions-item label="prompt-hash">
            <span class="mono">{{ callDetail.promptHash }}</span>
          </el-descriptions-item>
          <el-descriptions-item label="时间">{{ callDetail.createdAt }}</el-descriptions-item>
        </el-descriptions>
        <el-tabs v-model="callDetailTab" style="margin-top: 12px">
          <el-tab-pane label="prompt 摘要" name="prompt">
            <pre class="json-block">{{ callDetail.promptExcerpt }}</pre>
          </el-tab-pane>
          <el-tab-pane label="response 摘要" name="response">
            <pre class="json-block">{{ callDetail.responseExcerpt }}</pre>
          </el-tab-pane>
          <el-tab-pane v-if="callDetail.errMessage" label="错误信息" name="err">
            <el-alert type="error" :closable="false" :title="callDetail.errCode || 'error'" :description="callDetail.errMessage" />
          </el-tab-pane>
        </el-tabs>
      </div>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { Refresh as IconRefresh, MagicStick as IconMagicStick } from '@element-plus/icons-vue'
import {
  llmApi,
  type LlmCallLog,
  type LlmConfig,
  type OutlierRecord,
  type FallbackResult
} from '@/api/admin/llm'

const config = ref<LlmConfig | null>(null)

// ============================ dry-run ============================
const dryForm = reactive({
  raw: '',
  hintBrand: '',
  hintSeries: ''
})
const dryRunning = ref(false)
const dryResult = ref<FallbackResult | null>(null)

const dryResultType = computed(() => {
  if (!dryResult.value) return 'info'
  switch (dryResult.value.action) {
    case 'SUCCESS':
      return 'success' as const
    case 'ASK_USER':
      return 'warning' as const
    case 'DISABLED':
    case 'UNKNOWN':
    default:
      return 'danger' as const
  }
})

async function onDryRun() {
  if (!dryForm.raw.trim()) {
    ElMessage.warning('请填写「原始输入」')
    return
  }
  dryRunning.value = true
  try {
    const r = await llmApi.dryRun({
      raw: dryForm.raw.trim(),
      hintBrand: dryForm.hintBrand.trim() || undefined,
      hintSeries: dryForm.hintSeries.trim() || undefined
    })
    dryResult.value = r.data ?? null
  } catch (ex) {
    ElMessage.error('试调失败：' + ((ex as Error).message || ''))
  } finally {
    dryRunning.value = false
  }
}

function onClearDry() {
  dryForm.raw = ''
  dryForm.hintBrand = ''
  dryForm.hintSeries = ''
  dryResult.value = null
}

// ============================ tabs / lists ============================
const tab = ref<'calls' | 'outlier'>('calls')

// calls
const calls = ref<LlmCallLog[]>([])
const callsTotal = ref(0)
const callsLoading = ref(false)
const callStats = ref<Array<Record<string, unknown>> | null>(null)
const callsQuery = reactive<{ page: number; size: number; keyword: string; status: string; purpose: string }>({
  page: 1,
  size: 20,
  keyword: '',
  status: '',
  purpose: ''
})

async function reloadCalls() {
  callsLoading.value = true
  try {
    const r = await llmApi.calls({
      page: callsQuery.page,
      size: callsQuery.size,
      keyword: callsQuery.keyword,
      status: callsQuery.status || undefined,
      purpose: callsQuery.purpose || undefined
    })
    calls.value = r.data!.records
    callsTotal.value = r.data!.total ?? 0
  } finally {
    callsLoading.value = false
  }
  try {
    const s = await llmApi.callStats()
    callStats.value = s.data?.byStatus ?? null
  } catch {
    /* */
  }
}

const callDetailVisible = ref(false)
const callDetail = ref<LlmCallLog | null>(null)
const callDetailTab = ref<'prompt' | 'response' | 'err'>('prompt')

async function openCallDetail(row: LlmCallLog) {
  callDetailVisible.value = true
  callDetail.value = null
  try {
    const r = await llmApi.callDetail(row.id)
    callDetail.value = r.data ?? row
    callDetailTab.value = callDetail.value?.errMessage ? 'err' : 'prompt'
  } catch {
    callDetail.value = row
  }
}

// outlier
const outliers = ref<OutlierRecord[]>([])
const outlierTotal = ref(0)
const outlierLoading = ref(false)
const outlierStats = ref<Array<Record<string, unknown>> | null>(null)
const outlierQuery = reactive<{ page: number; size: number; keyword: string; status: string; reason: string }>({
  page: 1,
  size: 20,
  keyword: '',
  status: 'pending',
  reason: ''
})

async function reloadOutlier() {
  outlierLoading.value = true
  try {
    const r = await llmApi.outlier({
      page: outlierQuery.page,
      size: outlierQuery.size,
      keyword: outlierQuery.keyword,
      status: outlierQuery.status,
      reason: outlierQuery.reason || undefined
    })
    outliers.value = r.data!.records
    outlierTotal.value = r.data!.total ?? 0
  } finally {
    outlierLoading.value = false
  }
  try {
    const s = await llmApi.outlierStats()
    outlierStats.value = s.data?.byReason ?? null
  } catch {
    /* */
  }
}

function outlierTagType(s: string): 'info' | 'success' | 'warning' | 'danger' {
  if (s === 'pending') return 'warning'
  if (s === 'reviewed' || s === 'repaired') return 'success'
  if (s === 'dropped') return 'info'
  return 'danger'
}

// ============================ init ============================
onMounted(async () => {
  try {
    const r = await llmApi.config()
    config.value = r.data ?? null
  } catch {
    /* */
  }
  reloadCalls()
  reloadOutlier()
})
</script>

<style scoped lang="scss">
.admin-page {
  padding: 16px 20px;
}
.flex-row {
  display: flex;
  align-items: center;
  gap: 8px;
}
.flex-grow {
  flex-grow: 1;
}
.toolbar {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 12px;
  align-items: center;
}
.stat-pill {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin-left: auto;
}
.pager {
  margin-top: 12px;
  display: flex;
  justify-content: flex-end;
}
.dry-result {
  margin-top: 8px;
}
.dry-meta {
  margin-left: 8px;
  font-size: 12px;
}
.json-block {
  background: #f5f7fa;
  padding: 10px;
  border-radius: 4px;
  max-height: 360px;
  overflow: auto;
  font-size: 12px;
  font-family: ui-monospace, Menlo, Consolas, monospace;
  white-space: pre-wrap;
  word-break: break-all;
  margin-top: 8px;
}
.text-muted {
  color: #909399;
  font-size: 12px;
}
.mono {
  font-family: ui-monospace, Menlo, Consolas, monospace;
}
</style>
