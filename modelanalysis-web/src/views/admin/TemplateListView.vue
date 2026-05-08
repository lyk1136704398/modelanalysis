<template>
  <div class="page-container admin-page">
    <!-- draft 提示：提醒用户 draft 模板不参与解析 -->
    <el-alert
      v-if="draftCount > 0"
      type="warning"
      :closable="false"
      show-icon
      class="warn-banner"
    >
      <template #title>
        当前有 <b>{{ draftCount }}</b> 个模板是 <b>草稿</b> 状态，不会参与解析
      </template>
      <template #default>
        需要点该行右侧的
        <el-tag type="success" size="small" effect="plain">🚀 激活</el-tag>
        按钮才会生效。
        <el-button type="primary" link size="small" @click="filterDraftOnly">只看草稿</el-button>
      </template>
    </el-alert>

    <el-card shadow="never">
      <template #header>
        <div class="flex-row">
          <span class="flex-grow">🧩 模板管理</span>
          <el-button
            :icon="IconCheck"
            :loading="verifyRunning"
            type="success"
            plain
            @click="onVerifyTemplates"
          >
            ✅ 验证最新模板
          </el-button>
          <el-button
            :icon="IconMagicStick"
            :loading="inductionRunning"
            type="warning"
            plain
            @click="onRunInduction"
          >
            🤖 一键自动建模
          </el-button>
          <el-button :icon="IconRefresh" @click="onReloadRegistry">热刷模板缓存</el-button>
          <el-button type="primary" :icon="IconPlus" @click="openCreate">新建模板</el-button>
          <el-button :icon="IconUpload" plain @click="cfgDialogVisible = true">📥 导入系列配置</el-button>
        </div>
      </template>

      <div class="toolbar">
        <el-select
          v-model="filter.brandCode"
          placeholder="品牌"
          clearable
          style="width: 160px"
          @change="reload"
        >
          <el-option
            v-for="b in brands"
            :key="b.brandCode"
            :label="`${b.brandNameCn || b.brandCode}　(${b.brandCode})`"
            :value="b.brandCode"
          />
        </el-select>
        <el-select
          v-model="filter.status"
          placeholder="状态"
          clearable
          style="width: 150px"
          @change="reload"
        >
          <el-option label="草稿" value="draft" />
          <el-option label="待审核" value="pending_review" />
          <el-option label="已启用" value="active" />
          <el-option label="已归档" value="archived" />
        </el-select>
        <el-select
          v-model="filter.source"
          placeholder="来源"
          clearable
          style="width: 160px"
          @change="reload"
        >
          <el-option label="手工 manual" value="manual" />
          <el-option label="自动建模 MSA" value="msa" />
          <el-option label="大模型 llm" value="llm" />
          <el-option label="反馈 feedback" value="feedback" />
        </el-select>
        <el-input
          v-model="query.keyword"
          placeholder="按模板编码 / 签名串 / 备注搜索"
          clearable
          style="width: 280px"
          @keyup.enter="reload"
          @clear="reload"
        />
        <el-button :icon="IconSearch" @click="reload">查询</el-button>
      </div>

      <!-- 统计条：按当前筛选实时显示「共 N 个模板 / 真实金标解析覆盖率」等 -->
      <div v-if="stats" v-loading="statsLoading" class="stats-bar">
        <el-tag type="info" size="large" class="stats-tag">
          🧩 当前筛选：<b>{{ stats.templateCount }}</b> 个模板
        </el-tag>

        <!-- 真实覆盖率（来自 gold_dataset.parse_status，与筛选条件无关，恒为全局数字） -->
        <el-tooltip
          content="来源：gold_dataset.parse_status='parsed' 的行数 / 总金标数。这是真实覆盖率，与模板 support 字段无关。"
          placement="bottom"
        >
          <el-tag
            :type="realCovPct >= 90 ? 'success' : realCovPct >= 60 ? 'warning' : 'danger'"
            size="large"
            class="stats-tag"
            effect="plain"
          >
            ✅ 真实解析 <b>{{ stats.realParsed }}</b> / {{ stats.totalGold }} 条
            <b>（{{ realCovPct }}%）</b>
          </el-tag>
        </el-tooltip>

        <!-- 剩余待覆盖 -->
        <el-tooltip
          :content="`gold_dataset 中 failed=${stats.goldByStatus?.failed ?? 0} + mismatch=${stats.goldByStatus?.mismatch ?? 0} + pending=${stats.goldByStatus?.pending ?? 0} 条，这些跑 W3 自动建模后可产出 draft 模板覆盖`"
          placement="bottom"
        >
          <el-tag
            v-if="realRemain > 0"
            type="warning"
            size="large"
            class="stats-tag"
            effect="plain"
          >
            ⏳ 待覆盖 <b>{{ realRemain }}</b> 条
          </el-tag>
          <el-tag v-else type="success" size="large" class="stats-tag" effect="plain">
            🎉 全部解析完毕
          </el-tag>
        </el-tooltip>

        <el-tag v-if="stats.avgConfidence" type="info" size="default" effect="plain" class="stats-tag-small">
          🎯 avg confidence <b>{{ stats.avgConfidence }}</b>
        </el-tag>

        <!-- 按状态子计数（support 是估算值，括号内注明） -->
        <el-tooltip
          content="括号内为 support 估算值（manual=手填，msa=簇大小，多次 W3 重叠时可能虚高）"
          placement="bottom"
        >
          <span class="stats-sub">
            <el-tag
              v-for="(cnt, st) in stats.byStatus"
              :key="st"
              :type="statusColor(st)"
              size="small"
              class="stats-tag-small"
            >
              {{ statusText(st) }} {{ cnt }}
              <span v-if="stats.supportByStatus[st]" class="stats-hint">
                (~{{ stats.supportByStatus[st] }}条估)
              </span>
            </el-tag>
          </span>
        </el-tooltip>
      </div>

      <el-table :data="rows" v-loading="loading" border stripe size="small">
        <el-table-column label="模板编码" min-width="200" class-name="mono">
          <template #default="{ row }">
            <el-button link type="primary" class="tpl-code-link" @click.stop="openReview(row)">
              {{ row.templateCode }}
            </el-button>
          </template>
        </el-table-column>
        <el-table-column prop="brandCode" label="品牌" width="120" :formatter="brandFormatter" />
        <el-table-column prop="seriesCode" label="系列" width="100" class-name="mono" />
        <el-table-column prop="deviceTypeCode" label="设备类型" width="120" :formatter="deviceTypeFormatter" />
        <el-table-column prop="templateSignature" label="签名串" min-width="220" class-name="mono" show-overflow-tooltip />
        <el-table-column label="来源" width="110">
          <template #default="{ row }">
            <el-tag :type="sourceColor(row.source)" size="small" effect="plain">{{ sourceText(row.source) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="120">
          <template #default="{ row }">
            <el-tag :type="statusColor(row.status)" size="small">{{ statusText(row.status) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="样本数" width="90" align="center">
          <template #default="{ row }">
            <el-button
              v-if="row.support && row.support > 0"
              link
              type="primary"
              class="sample-count-link"
              @click.stop="openReview(row)"
            >
              {{ row.support }}
            </el-button>
            <span v-else class="text-muted">{{ row.support ?? 0 }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="grayRatio" label="灰度" width="80" />
        <el-table-column label="操作" width="380" fixed="right">
          <template #default="{ row }">
            <el-button
              size="small"
              type="primary"
              plain
              @click="openReview(row)"
            >
              🔍 审核
            </el-button>
            <el-button
              v-if="row.status !== 'active'"
              size="small"
              type="success"
              plain
              @click="onChangeStatus(row, 'active')"
            >
              🚀 激活
            </el-button>
            <el-button size="small" link type="primary" @click="openEdit(row)">编辑</el-button>
            <el-dropdown trigger="click" @command="(s) => onChangeStatus(row, s)">
              <el-button size="small" link type="warning">改状态</el-button>
              <template #dropdown>
                <el-dropdown-menu>
                  <el-dropdown-item command="draft">草稿</el-dropdown-item>
                  <el-dropdown-item command="pending_review">待审核</el-dropdown-item>
                  <el-dropdown-item command="active">已启用</el-dropdown-item>
                  <el-dropdown-item command="archived">已归档</el-dropdown-item>
                </el-dropdown-menu>
              </template>
            </el-dropdown>
            <el-popconfirm title="确认删除？" @confirm="onDelete(row)">
              <template #reference>
                <el-button size="small" link type="danger">删除</el-button>
              </template>
            </el-popconfirm>
          </template>
        </el-table-column>
      </el-table>

      <div class="pager">
        <el-pagination
          v-model:current-page="query.page"
          v-model:page-size="query.size"
          :total="total"
          :page-sizes="[10, 20, 50, 100]"
          background
          layout="total, sizes, prev, pager, next, jumper"
          @current-change="reload"
          @size-change="reload"
        />
      </div>
    </el-card>

    <!-- 编辑对话框 -->
    <el-dialog
      v-model="dialogVisible"
      :title="editing.id ? '编辑模板' : '新建模板'"
      width="900px"
      top="6vh"
    >
      <el-tabs v-model="activeTab">
        <el-tab-pane label="基本信息" name="meta">
          <el-form :model="editing" label-width="120px">
            <el-row :gutter="12">
              <el-col :span="12">
                <el-form-item label="模板编码" required>
                  <el-input v-model="editing.templateCode" :disabled="!!editing.id" placeholder="例：abb_SJ200_basic" />
                </el-form-item>
              </el-col>
              <el-col :span="12">
                <el-form-item label="签名串">
                  <el-input v-model="editing.templateSignature" class="mono" placeholder="可选，用于 L2 召回 / 模糊匹配" />
                </el-form-item>
              </el-col>
            </el-row>
            <el-row :gutter="12">
              <el-col :span="8">
                <el-form-item label="品牌" required>
                  <el-select v-model="editing.brandCode" filterable placeholder="选择品牌">
                    <el-option
                      v-for="b in brands"
                      :key="b.brandCode"
                      :label="`${b.brandNameCn || b.brandCode}　(${b.brandCode})`"
                      :value="b.brandCode"
                    />
                  </el-select>
                </el-form-item>
              </el-col>
              <el-col :span="8">
                <el-form-item label="系列" required>
                  <el-input v-model="editing.seriesCode" placeholder="例：SJ200（严格大小写不敏感）" />
                </el-form-item>
              </el-col>
              <el-col :span="8">
                <el-form-item label="设备类型" required>
                  <el-select v-model="editing.deviceTypeCode" filterable placeholder="选择设备类型">
                    <el-option
                      v-for="d in classifies"
                      :key="d.id"
                      :label="d.name"
                      :value="d.id"
                    />
                  </el-select>
                </el-form-item>
              </el-col>
            </el-row>
            <el-row :gutter="12">
              <el-col :span="8">
                <el-form-item label="状态">
                  <el-select v-model="editing.status">
                    <el-option label="草稿" value="draft" />
                    <el-option label="待审核" value="pending_review" />
                    <el-option label="已启用" value="active" />
                    <el-option label="已归档" value="archived" />
                  </el-select>
                </el-form-item>
              </el-col>
              <el-col :span="8">
                <el-form-item label="灰度比例">
                  <el-input-number v-model="editing.grayRatio" :step="0.1" :min="0" :max="1" :precision="3" />
                </el-form-item>
              </el-col>
              <el-col :span="8">
                <el-form-item label="样本数">
                  <el-input-number v-model="editing.support" :min="0" />
                </el-form-item>
              </el-col>
            </el-row>
            <el-form-item label="备注">
              <el-input v-model="editing.remark" type="textarea" :rows="2" />
            </el-form-item>
          </el-form>
        </el-tab-pane>

        <el-tab-pane label="结构与正则" name="struct">
          <el-form label-width="120px">
            <el-form-item label="结构定义">
              <el-input
                v-model="editing.templateStruct"
                type="textarea"
                :rows="14"
                class="mono"
                :placeholder="structPlaceholder"
              />
            </el-form-item>
            <el-form-item label="必填段位">
              <el-input
                v-model="editing.requiredSlots"
                type="textarea"
                :rows="2"
                class="mono"
                placeholder='例：["breaking","trip_curve","current","pole"]（可以留空）'
              />
            </el-form-item>
            <el-form-item label="样例输入">
              <el-input
                v-model="editing.exampleInputs"
                type="textarea"
                :rows="3"
                class="mono"
                placeholder='例：["iC65N C16 1P","iC65H D32 3P"]（可以留空）'
              />
            </el-form-item>
          </el-form>
        </el-tab-pane>

        <el-tab-pane label="正则试算" name="test">
          <el-form label-width="120px">
            <el-form-item label="正则表达式">
              <el-input
                v-model="testReq.regex"
                type="textarea"
                :rows="3"
                class="mono"
                placeholder="^iC65(?<breaking>[NHL])(?<curve>[BCDKZ])(?<current>\\d{1,3})(?<pole>[1-4])P$"
              />
            </el-form-item>
            <el-form-item label="样例输入">
              <el-input
                v-model="testReq.sample"
                class="mono"
                placeholder="iC65N C16 1P"
              />
            </el-form-item>
            <el-form-item label="去空白">
              <el-switch v-model="testReq.compactWhitespace" />
              <span class="text-muted" style="margin-left:8px;font-size:12px">
                与 L3 解析路径保持一致，建议打开
              </span>
            </el-form-item>
            <el-form-item>
              <el-button type="primary" :icon="IconMagicStick" :loading="testLoading" @click="onRegexTest">
                试算
              </el-button>
              <el-button :icon="IconCopyDocument" @click="copyToStruct">填回结构</el-button>
            </el-form-item>
            <el-form-item v-if="testResult" label="结果">
              <div class="test-result">
                <el-tag :type="testResult.matched ? 'success' : 'danger'">
                  {{ testResult.matched ? '✅ 全部命中' : '❌ 未命中' }}
                </el-tag>
                <span v-if="testResult.error" class="text-muted" style="margin-left:8px">
                  {{ testResult.error }}
                </span>
                <div class="mono compact-line">去空白后 = "{{ testResult.compact }}"</div>
                <el-table v-if="testResult.matched && testResult.groups?.length" :data="testResult.groups" border size="small">
                  <el-table-column prop="name" label="命名组" width="160" class-name="mono" />
                  <el-table-column prop="value" label="抽取值" min-width="180" class-name="mono" />
                  <el-table-column prop="start" label="起始位" width="80" />
                  <el-table-column prop="end" label="结束位" width="80" />
                </el-table>
              </div>
            </el-form-item>
          </el-form>
        </el-tab-pane>
      </el-tabs>

      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="onSave">保存</el-button>
      </template>
    </el-dialog>

    <!-- 模板审核抽屉 -->
    <el-drawer
      v-model="reviewVisible"
      :title="reviewData?.template?.templateCode ? `🔍 审核 · ${reviewData.template.templateCode}` : '🔍 模板审核'"
      direction="rtl"
      size="60%"
      :before-close="() => (reviewVisible = false)"
    >
      <div v-loading="reviewLoading" class="review-body">
        <template v-if="reviewData">
          <!-- 模板基础卡片 -->
          <el-descriptions :column="3" border size="small" class="review-meta">
            <el-descriptions-item label="品牌">
              <span class="mono">{{ reviewData.template.brandCode }}</span>
            </el-descriptions-item>
            <el-descriptions-item label="系列">
              <span class="mono">{{ reviewData.template.seriesCode }}</span>
            </el-descriptions-item>
            <el-descriptions-item label="来源">
              <el-tag :type="sourceColor(reviewData.template.source ?? '')" size="small" effect="plain">
                {{ sourceText(reviewData.template.source ?? '') }}
              </el-tag>
            </el-descriptions-item>
            <el-descriptions-item label="状态">
              <el-tag :type="statusColor(reviewData.template.status ?? '')" size="small">
                {{ statusText(reviewData.template.status ?? '') }}
              </el-tag>
            </el-descriptions-item>
            <el-descriptions-item label="样本数">
              <span class="mono">{{ reviewData.template.support ?? '-' }}</span>
            </el-descriptions-item>
            <el-descriptions-item label="confidence">
              <span class="mono">{{ reviewData.template.confidence ?? '-' }}</span>
            </el-descriptions-item>
            <el-descriptions-item label="正则" :span="3">
              <code class="regex-block">{{ reviewRegex }}</code>
            </el-descriptions-item>
          </el-descriptions>

          <!-- 命中统计 -->
          <div class="review-summary">
            <el-tag type="success" size="default">
              ✓ 命中 {{ reviewData.matchedCount ?? 0 }} / {{ reviewData.sampleCount ?? 0 }}
            </el-tag>
            <el-tag v-if="reviewMissCount > 0" type="danger" size="default">
              ✗ 未命中 {{ reviewMissCount }}
            </el-tag>
            <el-tag v-if="reviewDiffSum > 0" type="warning" size="default">
              ≠ 字段不一致 {{ reviewDiffSum }}
            </el-tag>
            <span v-if="reviewSampleEmpty" class="text-muted">
              （无关联簇 · 手工模板或 cluster_record 已被清理；可只看正则）
            </span>
          </div>

          <!-- 样本表 -->
          <el-table
            v-if="!reviewSampleEmpty"
            :data="reviewData.samples"
            border
            stripe
            size="small"
            class="review-table"
            row-class-name="reviewRowClass"
          >
            <el-table-column label="型号" min-width="200" class-name="mono">
              <template #default="{ row }">
                <div>{{ row.modelCode }}</div>
                <div v-if="row.normalized && row.normalized !== row.modelCode" class="normalized-line">
                  → {{ row.normalized }}
                </div>
              </template>
            </el-table-column>
            <el-table-column label="正则匹配" width="100" align="center">
              <template #default="{ row }">
                <el-tag v-if="row.matched" type="success" size="small">✓ 匹配</el-tag>
                <el-tag v-else type="danger" size="small">✗ 未命中</el-tag>
              </template>
            </el-table-column>
            <el-table-column label="抽出字段 / 与金标对比" min-width="320">
              <template #default="{ row }">
                <div v-if="!row.matched" class="text-muted">-</div>
                <div v-else>
                  <div
                    v-for="[k, v] in fieldEntries(row)"
                    :key="k"
                    class="kv-line"
                    :class="{ diff: row.diff && row.diff[k] }"
                  >
                    <span class="k mono">{{ k }}</span>
                    <span class="v mono">{{ v }}</span>
                    <span v-if="row.diff && row.diff[k]" class="gold mono">
                      ⚠ 金标={{ row.diff[k].gold }}
                    </span>
                  </div>
                </div>
              </template>
            </el-table-column>
          </el-table>
        </template>
      </div>

      <template #footer>
        <div class="review-footer">
          <el-button @click="reviewVisible = false">关闭</el-button>
          <el-button
            v-if="reviewData?.template?.status !== 'archived'"
            type="info"
            plain
            :loading="reviewActing"
            @click="onReviewStatus('archived')"
          >
            📦 归档（拒绝）
          </el-button>
          <el-button
            v-if="reviewData?.template?.status !== 'active'"
            type="success"
            :loading="reviewActing"
            @click="onReviewStatus('active')"
          >
            🚀 激活
          </el-button>
          <el-button
            v-if="reviewData"
            :loading="reviewLoading"
            @click="loadReview(reviewData.template.id!)"
          >
            🔄 重新加载
          </el-button>
        </div>
      </template>
    </el-drawer>

    <!-- 系列配置 JSON 导入 Dialog -->
    <el-dialog
      v-model="cfgDialogVisible"
      title="导入系列配置 JSON"
      width="720px"
      :close-on-click-modal="false"
    >
      <el-alert
        type="info"
        :closable="false"
        style="margin-bottom: 12px"
      >
        粘贴系列配置 JSON，导入后将自动生成 <b>model_template</b>（草稿）及 <b>slot_lookup</b> 映射表。
      </el-alert>
      <el-input
        v-model="cfgJson"
        type="textarea"
        :rows="18"
        placeholder="粘贴系列配置 JSON..."
        style="font-family: ui-monospace, Consolas, monospace; font-size: 12px"
      />
      <template v-if="cfgResult">
        <el-divider />
        <el-descriptions :column="2" border size="small">
          <el-descriptions-item label="template_code">{{ cfgResult.templateCode }}</el-descriptions-item>
          <el-descriptions-item label="slot_lookup 行数">{{ cfgResult.slotLookupRows }}</el-descriptions-item>
          <el-descriptions-item label="生成正则" :span="2">
            <code style="word-break:break-all;font-size:11px">{{ cfgResult.regex }}</code>
          </el-descriptions-item>
        </el-descriptions>
      </template>
      <template #footer>
        <el-button @click="cfgDialogVisible = false">关闭</el-button>
        <el-button type="primary" :loading="cfgImporting" @click="onImportConfig">导入</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox, ElNotification } from 'element-plus'
import { inductionApi } from '@/api/admin/induction'
import {
  Plus as IconPlus,
  Search as IconSearch,
  Refresh as IconRefresh,
  MagicStick as IconMagicStick,
  CopyDocument as IconCopyDocument,
  Check as IconCheck,
  Upload as IconUpload
} from '@element-plus/icons-vue'
import { goldApi } from '@/api/admin/gold'
import { configuratorApi, type ImportResult as CfgImportResult } from '@/api/admin/configurator'
import {
  templateApi,
  type ModelTemplate,
  type RegexTestResponse,
  type TemplateSampleRow,
  type TemplateSamplesResponse,
  type TemplateStats
} from '@/api/admin/template'
import { brandApi, type DictBrand } from '@/api/admin/brand'
import { classifyApi, type StandardClassify } from '@/api/admin/classify'

const loading = ref(false)
const saving = ref(false)
const rows = ref<ModelTemplate[]>([])
const total = ref(0)
const brands = ref<DictBrand[]>([])
const classifies = ref<StandardClassify[]>([])

const filter = reactive({ brandCode: '', status: '', source: '' })
const query = reactive({ page: 1, size: 20, keyword: '' })
const inductionRunning = ref(false)

const stats = ref<TemplateStats | null>(null)
const statsLoading = ref(false)

/** 真实解析覆盖率（来自 gold_dataset，不是 support 字段） */
const realCovPct = computed(() => {
  if (!stats.value?.totalGold) return 0
  return Math.round((stats.value.realParsed / stats.value.totalGold) * 1000) / 10
})
/** 尚未覆盖的金标数 */
const realRemain = computed(() => {
  if (!stats.value) return 0
  return stats.value.totalGold - stats.value.realParsed
})

/** 当前页 draft 模板数量（提醒用户）。跨页计数需要额外接口，这里足够 */
const draftCount = computed(() => rows.value.filter((r) => r.status === 'draft').length)

function filterDraftOnly() {
  filter.status = 'draft'
  query.page = 1
  reload()
}

const dialogVisible = ref(false)
const activeTab = ref('meta')
const editing = reactive<ModelTemplate>(emptyOne())

const testReq = reactive({ regex: '', sample: '', compactWhitespace: true })
const testResult = ref<RegexTestResponse | null>(null)
const testLoading = ref(false)

const structPlaceholder = `{
  "regex": "^iC65(?<breaking>[NHL])(?<curve>[BCDKZ])(?<current>\\\\d{1,3})(?<pole>[1-4])P$",
  "segments": [
    { "name": "series", "value": "iC65" },
    { "name": "breaking", "groupName": "breaking", "table": "iC65_BREAKING" },
    { "name": "trip_curve", "groupName": "curve", "table": "iC65_TRIP_CURVE" },
    { "name": "current", "groupName": "current", "table": "iC65_CURRENT", "unit": "A" },
    { "name": "pole", "groupName": "pole", "table": "iC65_POLE" }
  ]
}`

function emptyOne(): ModelTemplate {
  return {
    templateCode: '',
    brandCode: '',
    seriesCode: '',
    deviceTypeCode: '',
    templateSignature: '',
    templateStruct: '',
    requiredSlots: '',
    exampleInputs: '',
    status: 'draft',
    grayRatio: 1,
    support: 0,
    confidence: 1,
    remark: ''
  }
}

function statusColor(s: string) {
  return (
    {
      active: 'success',
      pending_review: 'warning',
      draft: 'info',
      archived: 'danger'
    }[s] || 'info'
  )
}

function statusText(s: string): string {
  return (
    {
      draft: '草稿',
      pending_review: '待审核',
      active: '已启用',
      archived: '已归档'
    }[s] || s
  )
}

function sourceColor(s?: string): 'primary' | 'success' | 'warning' | 'info' | 'danger' {
  const map: Record<string, 'primary' | 'success' | 'warning' | 'info' | 'danger'> = {
    manual: 'primary',
    msa: 'warning',
    llm: 'success',
    feedback: 'info'
  }
  return map[s || 'manual'] || 'info'
}

function sourceText(s?: string): string {
  return (
    {
      manual: '✋ 手工',
      msa: '🤖 自动',
      llm: '🧠 大模型',
      feedback: '📝 反馈'
    }[s || 'manual'] || (s || '-')
  )
}

async function reload() {
  loading.value = true
  try {
    const r = await templateApi.page({
      page: query.page,
      size: query.size,
      keyword: query.keyword,
      brandCode: filter.brandCode,
      status: filter.status,
      source: filter.source
    } as Record<string, unknown>)
    rows.value = r.data!.records
    total.value = r.data!.total
  } finally {
    loading.value = false
  }
  // 并行刷新统计（不阻塞列表渲染）
  loadStats()
}

async function loadStats() {
  statsLoading.value = true
  try {
    const r = await templateApi.stats({
      brandCode: filter.brandCode || undefined,
      status: filter.status || undefined,
      source: filter.source || undefined
    })
    stats.value = r.data ?? null
  } catch {
    // 统计失败不影响列表展示
  } finally {
    statsLoading.value = false
  }
}

async function loadDicts() {
  const [b, d] = await Promise.all([brandApi.list(), classifyApi.list()])
  brands.value = b.data || []
  classifies.value = d.data || []
}

function brandFormatter(_row: ModelTemplate, _col: unknown, code: string) {
  if (!code) return '-'
  const b = brands.value.find((x) => x.brandCode === code)
  return b?.brandNameCn ? `${b.brandNameCn}（${code}）` : code
}

function deviceTypeFormatter(_row: ModelTemplate, _col: unknown, code: string) {
  if (!code) return '-'
  const d = classifies.value.find((x) => x.id === code)
  return d?.name ? `${d.name}` : code
}

function openCreate() {
  Object.assign(editing, emptyOne())
  testReq.regex = ''
  testReq.sample = ''
  testResult.value = null
  activeTab.value = 'meta'
  dialogVisible.value = true
}

function openEdit(row: ModelTemplate) {
  Object.assign(editing, row)
  testResult.value = null
  // 自动从 templateStruct 抽取 regex 填入试算
  try {
    const obj = JSON.parse(editing.templateStruct || '{}')
    if (obj.regex) {
      testReq.regex = obj.regex
    }
    if (Array.isArray(obj.examples) && obj.examples[0]) {
      testReq.sample = obj.examples[0]
    } else {
      try {
        const ex = JSON.parse(editing.exampleInputs || '[]')
        if (Array.isArray(ex) && ex[0]) testReq.sample = ex[0]
      } catch {
        /* */
      }
    }
  } catch {
    /* */
  }
  activeTab.value = 'meta'
  dialogVisible.value = true
}

async function onSave() {
  if (!editing.templateCode || !editing.brandCode || !editing.seriesCode || !editing.deviceTypeCode) {
    ElMessage.warning('模板编码 / 品牌 / 系列 / 设备类型 都是必填项')
    return
  }
  if (!editing.templateStruct) {
    ElMessage.warning('请到「结构与正则」标签页填写「结构定义」')
    return
  }
  saving.value = true
  try {
    if (editing.id) {
      await templateApi.update(editing.id, editing)
    } else {
      await templateApi.create(editing)
    }
    ElMessage.success('保存成功（模板缓存已热刷）')
    dialogVisible.value = false
    reload()
  } finally {
    saving.value = false
  }
}

async function onDelete(row: ModelTemplate) {
  if (!row.id) return
  await templateApi.remove(row.id)
  ElMessage.success('已删除')
  reload()
}

async function onChangeStatus(row: ModelTemplate, status: string) {
  if (!row.id) return
  await templateApi.changeStatus(row.id, status)
  ElMessage.success(`状态已切换为：${statusText(status)}`)
  reload()
}

// ============================ 审核抽屉 ============================
const reviewVisible = ref(false)
const reviewLoading = ref(false)
const reviewActing = ref(false)
const reviewData = ref<TemplateSamplesResponse | null>(null)

const reviewSampleEmpty = computed(
  () => !reviewData.value?.samples || reviewData.value.samples.length === 0
)
const reviewMissCount = computed(() => {
  if (!reviewData.value?.samples) return 0
  return reviewData.value.samples.filter((s) => !s.matched).length
})
const reviewDiffSum = computed(() => {
  if (!reviewData.value?.samples) return 0
  return reviewData.value.samples.reduce((acc, s) => acc + (s.diffCount ?? 0), 0)
})
const reviewRegex = computed(() => {
  const struct = reviewData.value?.template?.templateStruct
  if (!struct) return ''
  try {
    const obj = JSON.parse(struct)
    return obj.regex || ''
  } catch {
    return ''
  }
})

function fieldEntries(row: TemplateSampleRow): Array<[string, string]> {
  const out: Array<[string, string]> = []
  if (row.literals) {
    for (const [k, v] of Object.entries(row.literals)) {
      out.push([k, v])
    }
  }
  if (row.groups) {
    for (const [k, v] of Object.entries(row.groups)) {
      out.push([k, v])
    }
  }
  return out
}

function openReview(row: ModelTemplate) {
  if (!row.id) return
  reviewVisible.value = true
  reviewData.value = null
  loadReview(row.id)
}

async function loadReview(id: number) {
  reviewLoading.value = true
  try {
    const r = await templateApi.samples(id)
    reviewData.value = r.data ?? null
  } catch (ex) {
    ElMessage.error('加载样本失败：' + ((ex as Error).message || ''))
  } finally {
    reviewLoading.value = false
  }
}

async function onReviewStatus(status: 'active' | 'archived') {
  if (!reviewData.value?.template?.id) return
  reviewActing.value = true
  try {
    await templateApi.changeStatus(reviewData.value.template.id, status)
    ElMessage.success(`状态已切换为：${statusText(status)}（缓存已热刷）`)
    // 刷新抽屉状态 + 列表
    await loadReview(reviewData.value.template.id)
    reload()
    if (status === 'active' || status === 'archived') {
      // 审核完一条自动关上抽屉，方便处理下一个
      reviewVisible.value = false
    }
  } finally {
    reviewActing.value = false
  }
}

async function onReloadRegistry() {
  await templateApi.reload()
  ElMessage.success('模板缓存已热刷')
}

// ============================ 一键验证最新模板 ============================
const verifyRunning = ref(false)

async function onVerifyTemplates() {
  try {
    await ElMessageBox.confirm(
      '将对所有 status=failed / mismatch 的金标行重跑解析，验证最新激活的模板覆盖率。可能耗时数秒。',
      '✅ 验证最新模板',
      { confirmButtonText: '开始', cancelButtonText: '取消', type: 'success' }
    )
  } catch {
    return
  }
  verifyRunning.value = true
  const t0 = Date.now()
  try {
    // 先确保模板缓存最新
    await templateApi.reload()
    // 再跑 failed + mismatch
    const r1 = await goldApi.runBatch({ status: 'failed', limit: 1000 })
    const r2 = await goldApi.runBatch({ status: 'mismatch', limit: 1000 })
    const a = r1.data!
    const b = r2.data!
    const newParsed = (a.parsed ?? 0) + (b.parsed ?? 0)
    ElNotification({
      title: `✅ 验证完成（前端耗时 ${Date.now() - t0}ms）`,
      type: 'success',
      duration: 0,
      message:
        `failed 重跑 ${a.total} 行 → parsed ${a.parsed} | mismatch ${a.mismatch} | failed ${a.failed}\n` +
        `mismatch 重跑 ${b.total} 行 → parsed ${b.parsed} | mismatch ${b.mismatch} | failed ${b.failed}\n` +
        `合计本轮新解析 ${newParsed} 行`
    })
  } catch (ex) {
    ElMessage.error('验证失败：' + ((ex as Error).message || '未知错误'))
  } finally {
    verifyRunning.value = false
  }
}

async function onRunInduction() {
  try {
    await ElMessageBox.confirm(
      '将对未通过的金标行做聚类 + 模板归纳，自动产出的模板会以 status=draft、source=msa 落库，不会立即影响线上解析。是否继续？',
      '🤖 一键自动建模 (W3)',
      {
        confirmButtonText: '继续',
        cancelButtonText: '取消',
        type: 'info'
      }
    )
  } catch {
    return
  }
  inductionRunning.value = true
  try {
    const r = await inductionApi.run(true, false)
    const d = r.data!
    const hist = d.confidenceHistogram || {}
    ElNotification({
      title: `🤖 自动建模完成 (job=${d.jobCode})`,
      type: 'success',
      duration: 0,
      message: `共聚 ${d.clustersFound} 个簇，候选 ${d.candidatesGenerated} 个，新落库 draft ${d.candidatesDrafted} 个，跳过 ${d.candidatesSkipped} 个。\n` +
        `confidence 分布：满分 ${hist['conf_1.0'] || 0} / ≥0.8 ${hist['conf_0.8_to_1.0'] || 0} / ≥0.6 ${hist['conf_0.6_to_0.8'] || 0} / 其余 ${(hist['conf_0.4_to_0.6'] || 0) + (hist['conf_below_0.4'] || 0)}\n` +
        `耗时 ${d.costMs} ms`
    })
    filter.source = 'msa'
    filter.status = 'draft'
    query.page = 1
    await reload()
  } catch (ex) {
    ElMessage.error('自动建模失败：' + ((ex as Error).message || '未知错误'))
  } finally {
    inductionRunning.value = false
  }
}

async function onRegexTest() {
  if (!testReq.regex || !testReq.sample) {
    ElMessage.warning('请填写正则表达式与样例输入')
    return
  }
  testLoading.value = true
  try {
    const r = await templateApi.regexTest({
      regex: testReq.regex,
      sample: testReq.sample,
      compactWhitespace: testReq.compactWhitespace
    })
    testResult.value = r.data!
  } finally {
    testLoading.value = false
  }
}

function copyToStruct() {
  if (!testReq.regex) return
  let obj: Record<string, unknown> = {}
  try {
    obj = editing.templateStruct ? JSON.parse(editing.templateStruct) : {}
  } catch {
    obj = {}
  }
  obj.regex = testReq.regex
  if (!Array.isArray(obj.segments)) {
    obj.segments = []
  }
  editing.templateStruct = JSON.stringify(obj, null, 2)
  activeTab.value = 'struct'
  ElMessage.success('已写入「结构定义」的 regex 字段')
}

const cfgDialogVisible = ref(false)
const cfgJson = ref('')
const cfgImporting = ref(false)
const cfgResult = ref<CfgImportResult | null>(null)

async function onImportConfig() {
  if (!cfgJson.value.trim()) {
    ElMessage.warning('请先粘贴系列配置 JSON')
    return
  }
  cfgImporting.value = true
  cfgResult.value = null
  try {
    const r = await configuratorApi.importConfig(cfgJson.value.trim())
    cfgResult.value = r.data!
    ElMessage.success(`导入成功：${r.data!.templateCode}，写入 ${r.data!.slotLookupRows} 条 slot_lookup`)
    reload()
  } catch (ex) {
    ElMessage.error('导入失败：' + ((ex as Error).message || '未知错误'))
  } finally {
    cfgImporting.value = false
  }
}

const route = useRoute()

onMounted(async () => {
  await loadDicts()
  // 支持从外部跳转携带 query 自动应用过滤（如金标上传完跳来筛 draft）
  const qs = route.query
  if (typeof qs.source === 'string') filter.source = qs.source
  if (typeof qs.status === 'string') filter.status = qs.status
  if (typeof qs.brand === 'string') filter.brandCode = qs.brand
  reload()
})
</script>

<style scoped lang="scss">
.admin-page { padding: 16px 20px; }
.toolbar { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; margin-bottom: 12px; }
.stats-bar {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-items: center;
  padding: 8px 12px;
  margin-bottom: 12px;
  border-radius: 4px;
  background: linear-gradient(90deg, #ecf5ff 0%, #f0f9eb 100%);
  border: 1px dashed #c6e2ff;
}
.stats-tag { font-size: 14px; }
.stats-tag-small { font-size: 12px; }
.stats-hint { color: #909399; font-size: 12px; margin-left: 4px; }
.tpl-code-link {
  font-weight: 600;
  padding: 0 !important;
  text-align: left;
  justify-content: flex-start !important;
}
.pager { margin-top: 12px; display: flex; justify-content: flex-end; }
.test-result { width: 100%; }
.compact-line { font-size: 12px; color: #909399; margin: 6px 0 10px; }
.warn-banner {
  margin-bottom: 12px;
  font-size: 14px;
  :deep(.el-alert__title) {
    font-size: 14px;
    font-weight: 600;
  }
}
/* 审核抽屉 */
.review-body {
  padding: 0 4px;
}
.review-meta {
  margin-bottom: 12px;
}
.regex-block {
  display: block;
  background: #f5f7fa;
  padding: 8px 12px;
  border-radius: 4px;
  font-size: 12px;
  font-family: ui-monospace, Menlo, Consolas, monospace;
  word-break: break-all;
  white-space: pre-wrap;
  color: #c41d7f;
}
.review-summary {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-items: center;
  margin-bottom: 12px;
}
.review-table {
  margin-top: 4px;
}
.sample-count-link {
  font-weight: 600;
  text-decoration: underline;
  text-underline-offset: 3px;
}
.normalized-line {
  font-size: 11.5px;
  color: #909399;
  margin-top: 2px;
}
.kv-line {
  font-size: 12px;
  line-height: 1.7;
  display: flex;
  gap: 8px;
  align-items: baseline;
  &.diff {
    background: #fef0f0;
    padding: 0 4px;
    border-radius: 2px;
  }
  .k {
    color: #909399;
    min-width: 90px;
  }
  .v {
    color: #303133;
    font-weight: 500;
  }
  .gold {
    color: #f56c6c;
    font-size: 11px;
  }
}
.review-footer {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
  width: 100%;
}
</style>
