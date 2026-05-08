<template>
  <div class="page-container admin-page">
    <el-card shadow="never">
      <template #header>
        <div class="flex-row">
          <span class="flex-grow">🛠️ 规范化规则</span>
          <el-button :icon="IconRefresh" @click="onReload">热刷规则</el-button>
          <el-button type="primary" :icon="IconPlus" @click="openCreate">新建规则</el-button>
        </div>
      </template>

      <div class="toolbar">
        <el-radio-group v-model="filter.category" size="small" @change="reload">
          <el-radio-button label="">全部</el-radio-button>
          <el-radio-button v-for="c in categories" :key="c" :label="c">{{ phaseText(c) }}</el-radio-button>
        </el-radio-group>
        <el-select
          v-model="filter.status"
          placeholder="状态"
          clearable
          style="width: 120px"
          @change="reload"
        >
          <el-option label="已启用" value="active" />
          <el-option label="已停用" value="inactive" />
        </el-select>
        <el-input
          v-model="query.keyword"
          placeholder="按规则编码 / 匹配模式 / 备注搜索"
          clearable
          style="width: 280px"
          @keyup.enter="reload"
          @clear="reload"
        />
        <el-button :icon="IconSearch" @click="reload">查询</el-button>
      </div>

      <el-table :data="rows" v-loading="loading" border stripe size="small">
        <el-table-column prop="ruleCategory" label="阶段" width="120">
          <template #default="{ row }">
            <el-tag size="small" :type="phaseColor(row.ruleCategory)">{{ phaseText(row.ruleCategory) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="ruleCode" label="规则编码" width="200" class-name="mono" />
        <el-table-column prop="pattern" label="匹配模式" min-width="240" class-name="mono" show-overflow-tooltip />
        <el-table-column prop="replacement" label="替换为" min-width="120" class-name="mono" show-overflow-tooltip />
        <el-table-column prop="scope" label="作用范围" width="150" class-name="mono" />
        <el-table-column prop="priority" label="优先级" width="80" />
        <el-table-column label="是正则" width="80">
          <template #default="{ row }">
            <el-tag size="small" :type="row.isRegex === 1 ? 'success' : 'info'">
              {{ row.isRegex === 1 ? '是' : '否' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="90">
          <template #default="{ row }">
            <el-switch
              :model-value="row.status === 'active'"
              @change="onToggle(row)"
            />
          </template>
        </el-table-column>
        <el-table-column prop="remark" label="备注" min-width="180" show-overflow-tooltip />
        <el-table-column label="操作" width="160" fixed="right">
          <template #default="{ row }">
            <el-button size="small" link type="primary" @click="openEdit(row)">编辑</el-button>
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
          :page-sizes="[20, 50, 100]"
          background
          layout="total, sizes, prev, pager, next, jumper"
          @current-change="reload"
          @size-change="reload"
        />
      </div>
    </el-card>

    <el-dialog v-model="dialogVisible" :title="editing.id ? '编辑规则' : '新建规则'" width="640px">
      <el-form :model="editing" label-width="120px">
        <el-form-item label="阶段" required>
          <el-select v-model="editing.ruleCategory" placeholder="选择规则阶段">
            <el-option
              v-for="c in categories"
              :key="c"
              :label="`${phaseText(c)}　(${c})`"
              :value="c"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="规则编码" required>
          <el-input v-model="editing.ruleCode" :disabled="!!editing.id" placeholder="例：conf_o_to_0" />
        </el-form-item>
        <el-form-item label="匹配模式" required>
          <el-input
            v-model="editing.pattern"
            type="textarea"
            :rows="2"
            class="mono"
            placeholder="正则如 (?<=\\d)O(?=\\d|$) 或预置代码 __NFKC__"
          />
        </el-form-item>
        <el-form-item label="替换为">
          <el-input v-model="editing.replacement" class="mono" placeholder="例：0 / $1，可以留空" />
        </el-form-item>
        <el-form-item label="作用范围">
          <el-input v-model="editing.scope" class="mono" placeholder="例：all / brand:schneider / series:iC65" />
        </el-form-item>
        <el-row :gutter="12">
          <el-col :span="12">
            <el-form-item label="优先级">
              <el-input-number v-model="editing.priority" :min="0" :max="999" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="是否正则">
              <el-switch v-model="editing.isRegex" :active-value="1" :inactive-value="0" />
            </el-form-item>
          </el-col>
        </el-row>
        <el-form-item label="状态">
          <el-select v-model="editing.status">
            <el-option label="已启用" value="active" />
            <el-option label="已停用" value="inactive" />
          </el-select>
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="editing.remark" type="textarea" :rows="2" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="onSave">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { Plus as IconPlus, Search as IconSearch, Refresh as IconRefresh } from '@element-plus/icons-vue'
import { normRuleApi, type NormalizationRule } from '@/api/admin/normRule'

const loading = ref(false)
const saving = ref(false)
const rows = ref<NormalizationRule[]>([])
const total = ref(0)
const categories = ref<string[]>([])

const filter = reactive({ category: '', status: '' })
const query = reactive({ page: 1, size: 50, keyword: '' })

const dialogVisible = ref(false)
const editing = reactive<NormalizationRule>(emptyOne())

function emptyOne(): NormalizationRule {
  return {
    ruleCategory: 'confusable',
    ruleCode: '',
    pattern: '',
    replacement: '',
    scope: 'all',
    priority: 100,
    isRegex: 1,
    status: 'active',
    source: 'manual',
    remark: ''
  }
}

function phaseColor(p: string) {
  return (
    {
      charset: '',
      confusable: 'success',
      separator: 'warning',
      noise: 'danger',
      segment: 'info',
      did_you_mean: 'primary'
    }[p] || ''
  )
}

function phaseText(p: string): string {
  return (
    {
      charset: '字符集规范化',
      confusable: '易混淆字符',
      separator: '分隔符',
      noise: '噪声过滤',
      segment: '分段处理',
      did_you_mean: '纠错建议'
    } as Record<string, string>
  )[p] || p
}

async function reload() {
  loading.value = true
  try {
    const r = await normRuleApi.page({
      page: query.page,
      size: query.size,
      keyword: query.keyword,
      category: filter.category,
      status: filter.status
    })
    rows.value = r.data!.records
    total.value = r.data!.total
  } finally {
    loading.value = false
  }
}

async function loadCategories() {
  const r = await normRuleApi.categories()
  categories.value = r.data || []
}

function openCreate() {
  Object.assign(editing, emptyOne())
  dialogVisible.value = true
}

function openEdit(row: NormalizationRule) {
  Object.assign(editing, row)
  dialogVisible.value = true
}

async function onSave() {
  if (!editing.ruleCategory || !editing.ruleCode || !editing.pattern) {
    ElMessage.warning('阶段 / 规则编码 / 匹配模式 都是必填项')
    return
  }
  saving.value = true
  try {
    if (editing.id) {
      await normRuleApi.update(editing.id, editing)
    } else {
      await normRuleApi.create(editing)
    }
    ElMessage.success('保存成功（已热刷）')
    dialogVisible.value = false
    reload()
  } finally {
    saving.value = false
  }
}

async function onDelete(row: NormalizationRule) {
  if (!row.id) return
  await normRuleApi.remove(row.id)
  ElMessage.success('已删除')
  reload()
}

async function onToggle(row: NormalizationRule) {
  if (!row.id) return
  await normRuleApi.toggle(row.id)
  reload()
}

async function onReload() {
  await normRuleApi.reload()
  ElMessage.success('规范化规则缓存已热刷（已广播到其他节点）')
}

onMounted(async () => {
  await loadCategories()
  reload()
})
</script>

<style scoped lang="scss">
.admin-page { padding: 16px 20px; }
.toolbar { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; margin-bottom: 12px; }
.pager { margin-top: 12px; display: flex; justify-content: flex-end; }
</style>
