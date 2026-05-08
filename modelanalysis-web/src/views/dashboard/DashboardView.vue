<template>
  <div class="page-container dashboard-page">
    <el-row :gutter="16">
      <el-col :xs="12" :sm="8" :md="6" v-for="card in cards" :key="card.label">
        <el-card shadow="hover" class="metric-card" @click="card.path && router.push(card.path)">
          <div class="metric-row">
            <div>
              <div class="text-muted">{{ card.label }}</div>
              <div class="metric-value">{{ card.value }}</div>
            </div>
            <component :is="card.icon" class="metric-icon" />
          </div>
          <div class="text-muted hint">{{ card.hint }}</div>
        </el-card>
      </el-col>
    </el-row>

    <el-row :gutter="16" class="info-row">
      <el-col :xs="24" :md="12">
        <el-card shadow="never">
          <template #header>
            <span>🧩 模板状态分布</span>
          </template>
          <el-row :gutter="8">
            <el-col :span="6" v-for="(v, k) in tplBreakdown" :key="k">
              <div class="tpl-cell">
                <div class="tpl-key">{{ k }}</div>
                <div class="tpl-val">{{ v }}</div>
              </div>
            </el-col>
          </el-row>
        </el-card>
      </el-col>
      <el-col :xs="24" :md="12">
        <el-card shadow="never">
          <template #header>
            <span>📌 W2 阶段进度</span>
          </template>
          <ul class="todo-list">
            <li>✅ L1 规范化管道（6 phase + Redis Pub/Sub 热刷）</li>
            <li>✅ L3 模板驱动段位解析 + slot_lookup 查表</li>
            <li>✅ POST /api/parse 单条解析端到端</li>
            <li>✅ 模板 / Slot / 字典 / 规则 全套后台 CRUD</li>
            <li>✅ 正则在线试算（命名捕获组高亮）</li>
            <li>⏳ W3 起接入 50k 数据导入 + S0 质量门 + S1 二级签名分簇</li>
          </ul>
        </el-card>
      </el-col>
    </el-row>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import {
  Histogram,
  MagicStick,
  Connection,
  DataAnalysis,
  Files,
  Grid,
  Reading,
  SetUp
} from '@element-plus/icons-vue'
import { statsApi, type StatsOverview } from '@/api/admin/stats'

const router = useRouter()
const stats = ref<StatsOverview | null>(null)

const tplTotal = computed(() => {
  const t = stats.value?.template
  if (!t) return 0
  return (t.draft || 0) + (t.pending_review || 0) + (t.active || 0) + (t.archived || 0)
})

const tplBreakdown = computed(() => ({
  draft: stats.value?.template?.draft || 0,
  pending: stats.value?.template?.pending_review || 0,
  active: stats.value?.template?.active || 0,
  archived: stats.value?.template?.archived || 0
}))

const cards = computed(() => [
  {
    label: '可用模板（active）',
    value: stats.value?.template?.active ?? '-',
    hint: `共 ${tplTotal.value} 个，点击进入管理`,
    icon: Files,
    path: '/admin/template'
  },
  {
    label: 'slot_lookup',
    value: stats.value?.slotLookup ?? '-',
    hint: 'W2 末建议 ≥ 300，点击进入管理',
    icon: Grid,
    path: '/admin/slot-lookup'
  },
  {
    label: '系列字典',
    value: stats.value?.series ?? '-',
    hint: '点击进入系列管理',
    icon: Reading,
    path: '/admin/series'
  },
  {
    label: '设备类型',
    value: stats.value?.deviceType ?? '-',
    hint: '点击进入设备类型管理',
    icon: SetUp,
    path: '/admin/device-type'
  },
  {
    label: '品牌字典',
    value: stats.value?.brand ?? '-',
    hint: '点击进入品牌管理',
    icon: MagicStick,
    path: '/admin/brand'
  },
  {
    label: '规范化规则（active）',
    value: stats.value?.normalizationRule ?? '-',
    hint: '点击进入规则管理',
    icon: Connection,
    path: '/admin/normalization-rule'
  },
  {
    label: '单条解析',
    value: '试算',
    hint: '快速试算入口',
    icon: DataAnalysis,
    path: '/parse'
  },
  {
    label: '系统自检',
    value: '✓',
    hint: 'Redis / LLM / Embedding',
    icon: Histogram,
    path: '/health'
  }
])

async function load() {
  try {
    const r = await statsApi.overview()
    stats.value = r.data!
  } catch {
    /* 忽略：未登录或服务未起 */
  }
}

onMounted(load)
</script>

<style scoped lang="scss">
.dashboard-page {
  padding: 16px 20px;
}
.metric-card {
  cursor: pointer;
  transition: transform 0.15s, box-shadow 0.15s;
  margin-bottom: 12px;
  &:hover {
    transform: translateY(-2px);
  }
}
.metric-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
}
.metric-value {
  font-size: 26px;
  font-weight: 700;
  color: #303133;
  margin-top: 4px;
}
.metric-icon {
  width: 36px;
  height: 36px;
  color: #c0c4cc;
}
.hint {
  font-size: 12px;
  margin-top: 8px;
}
.info-row {
  margin-top: 8px;
}
.tpl-cell {
  background: #f5f7fa;
  border-radius: 6px;
  padding: 14px;
  text-align: center;
}
.tpl-key {
  font-size: 12px;
  color: #909399;
  text-transform: uppercase;
  letter-spacing: 1px;
}
.tpl-val {
  font-size: 22px;
  font-weight: 700;
  color: #303133;
  margin-top: 4px;
}
.todo-list {
  margin: 0;
  padding-left: 20px;
  line-height: 1.9;
}
</style>
