<template>
  <div class="page-container admin-page">
    <el-row :gutter="12">
      <!-- 左：表名导航 -->
      <el-col :xs="24" :md="6" :lg="5">
        <el-card shadow="never" class="left-card">
          <template #header>
            <div class="flex-row">
              <span class="flex-grow">📂 段位表</span>
              <el-button :icon="IconRefresh" link size="small" @click="loadTables">刷新</el-button>
            </div>
          </template>
          <el-input
            v-model="tableFilter"
            size="small"
            placeholder="过滤"
            clearable
            class="mono"
            style="margin-bottom: 8px"
          />
          <div class="table-list">
            <div
              v-for="name in filteredTables"
              :key="name"
              class="table-item mono"
              :class="{ active: currentTable === name }"
              @click="selectTable(name)"
            >
              {{ name }}
            </div>
            <el-empty
              v-if="filteredTables.length === 0"
              description="暂无段位表，先导入或新建一条数据"
              :image-size="40"
            />
          </div>
        </el-card>
      </el-col>

      <!-- 右：明细 -->
      <el-col :xs="24" :md="18" :lg="19">
        <el-card shadow="never">
          <template #header>
            <div class="flex-row">
              <span class="flex-grow">
                🧱 段位映射明细
                <span v-if="currentTable" class="mono" style="margin-left: 8px; color: #67c23a">
                  · {{ currentTable }}
                </span>
              </span>
              <el-button :icon="IconUpload" @click="bulkVisible = true">批量导入</el-button>
              <el-button type="primary" :icon="IconPlus" @click="openCreate">新建条目</el-button>
              <el-button :icon="IconRefresh" @click="onReloadCache">热刷缓存</el-button>
            </div>
          </template>

          <div class="toolbar">
            <el-input
              v-model="filter.contextKey"
              placeholder="上下文键（默认 *）"
              clearable
              style="width: 220px"
              @keyup.enter="reload"
              @clear="reload"
            />
            <el-input
              v-model="query.keyword"
              placeholder="按原始字符 / 解析值搜索"
              clearable
              style="width: 240px"
              @keyup.enter="reload"
              @clear="reload"
            />
            <el-button :icon="IconSearch" @click="reload">查询</el-button>
          </div>

          <el-table :data="rows" v-loading="loading" border stripe size="small">
            <el-table-column prop="tableName" label="表名" width="160" class-name="mono" />
            <el-table-column prop="contextKey" label="上下文" width="100" class-name="mono" />
            <el-table-column prop="rawChar" label="原字符" width="80" class-name="mono" />
            <el-table-column prop="parsedValue" label="解析值" min-width="160" />
            <el-table-column prop="numericValue" label="数值" width="90" />
            <el-table-column prop="unit" label="单位" width="70" />
            <el-table-column prop="confidence" label="置信" width="80" />
            <el-table-column prop="source" label="来源" width="90" />
            <el-table-column prop="remark" label="备注" min-width="160" show-overflow-tooltip />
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
              :page-sizes="[10, 20, 50, 100]"
              background
              layout="total, sizes, prev, pager, next, jumper"
              @current-change="reload"
              @size-change="reload"
            />
          </div>
        </el-card>
      </el-col>
    </el-row>

    <!-- 编辑对话框 -->
    <el-dialog v-model="dialogVisible" :title="editing.id ? '编辑条目' : '新建条目'" width="540px">
      <el-form :model="editing" label-width="100px">
        <el-form-item label="表名" required>
          <el-input v-model="editing.tableName" :disabled="!!editing.id" placeholder="例：iC65_BREAKING" />
        </el-form-item>
        <el-form-item label="上下文键">
          <el-input v-model="editing.contextKey" placeholder="默认 *（通配）" />
        </el-form-item>
        <el-form-item label="原字符" required>
          <el-input v-model="editing.rawChar" placeholder="例：N / 16 / 630" />
        </el-form-item>
        <el-form-item label="解析值" required>
          <el-input v-model="editing.parsedValue" placeholder="例：6kA / 16A / 630A" />
        </el-form-item>
        <el-form-item label="数值">
          <el-input-number v-model="editing.numericValue" :precision="4" :step="1" :controls="false" style="width:100%" />
        </el-form-item>
        <el-form-item label="单位">
          <el-input v-model="editing.unit" placeholder="例：A / kA / P" />
        </el-form-item>
        <el-form-item label="置信度">
          <el-input-number v-model="editing.confidence" :precision="3" :step="0.1" :min="0" :max="1" />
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

    <!-- 批量导入对话框 -->
    <el-dialog v-model="bulkVisible" title="批量导入段位映射" width="640px">
      <el-form :model="bulk" label-width="110px">
        <el-form-item label="表名" required>
          <el-input v-model="bulk.tableName" placeholder="例：iC65_CURRENT" />
        </el-form-item>
        <el-form-item label="上下文键">
          <el-input v-model="bulk.contextKey" placeholder="默认 *（通配）" />
        </el-form-item>
        <el-form-item label="覆盖已存在">
          <el-switch v-model="bulk.overwrite" />
          <span class="text-muted" style="margin-left:8px;font-size:12px">
            关闭=已存在条目跳过，打开=覆盖重写
          </span>
        </el-form-item>
        <el-form-item label="数据">
          <el-input
            v-model="bulkRaw"
            type="textarea"
            :rows="10"
            class="mono"
            placeholder="每行一条，逗号分隔：原字符,解析值,数值,单位
示例：
1,1A,1,A
16,16A,16,A
N,6kA,6,kA"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="bulkVisible = false">取消</el-button>
        <el-button type="primary" :loading="bulkSaving" @click="onBulk">导入</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  Plus as IconPlus,
  Search as IconSearch,
  Refresh as IconRefresh,
  Upload as IconUpload
} from '@element-plus/icons-vue'
import { slotLookupApi, type SlotLookup } from '@/api/admin/slotLookup'

const loading = ref(false)
const saving = ref(false)
const rows = ref<SlotLookup[]>([])
const total = ref(0)
const tables = ref<string[]>([])
const currentTable = ref('')
const tableFilter = ref('')

const filter = reactive({ contextKey: '' })
const query = reactive({ page: 1, size: 20, keyword: '' })

const dialogVisible = ref(false)
const editing = reactive<SlotLookup>(emptyOne())

const bulkVisible = ref(false)
const bulkSaving = ref(false)
const bulk = reactive({ tableName: '', contextKey: '*', overwrite: false })
const bulkRaw = ref('')

const filteredTables = computed(() => {
  const k = tableFilter.value.trim().toLowerCase()
  if (!k) return tables.value
  return tables.value.filter((t) => t.toLowerCase().includes(k))
})

function emptyOne(): SlotLookup {
  return {
    tableName: currentTable.value || '',
    contextKey: '*',
    rawChar: '',
    parsedValue: '',
    numericValue: null,
    unit: '',
    confidence: 1,
    source: 'manual',
    remark: '',
    status: 1
  }
}

async function loadTables() {
  const r = await slotLookupApi.tables()
  tables.value = r.data || []
  if (tables.value.length > 0 && !currentTable.value) {
    currentTable.value = tables.value[0]
  }
  reload()
}

function selectTable(name: string) {
  currentTable.value = name
  query.page = 1
  reload()
}

async function reload() {
  loading.value = true
  try {
    const r = await slotLookupApi.page({
      page: query.page,
      size: query.size,
      keyword: query.keyword,
      tableName: currentTable.value,
      contextKey: filter.contextKey
    })
    rows.value = r.data!.records
    total.value = r.data!.total
  } finally {
    loading.value = false
  }
}

function openCreate() {
  Object.assign(editing, emptyOne())
  dialogVisible.value = true
}

function openEdit(row: SlotLookup) {
  Object.assign(editing, row)
  dialogVisible.value = true
}

async function onSave() {
  if (!editing.tableName || !editing.rawChar || !editing.parsedValue) {
    ElMessage.warning('表名 / 原字符 / 解析值 都是必填项')
    return
  }
  saving.value = true
  try {
    if (editing.id) {
      await slotLookupApi.update(editing.id, editing)
    } else {
      await slotLookupApi.create(editing)
    }
    ElMessage.success('保存成功（缓存已热刷）')
    dialogVisible.value = false
    await loadTables()
  } finally {
    saving.value = false
  }
}

async function onDelete(row: SlotLookup) {
  if (!row.id) return
  await slotLookupApi.remove(row.id)
  ElMessage.success('已删除')
  await loadTables()
}

async function onBulk() {
  if (!bulk.tableName) {
    ElMessage.warning('表名为必填项')
    return
  }
  const lines = bulkRaw.value.split(/\r?\n/).map((l) => l.trim()).filter(Boolean)
  if (lines.length === 0) {
    ElMessage.warning('请至少粘贴一行数据')
    return
  }
  bulkSaving.value = true
  try {
    const r = await slotLookupApi.bulk({
      tableName: bulk.tableName,
      contextKey: bulk.contextKey,
      overwrite: bulk.overwrite,
      lines
    })
    const s = r.data!
    await ElMessageBox.alert(
      `新增 ${s.inserted}，更新 ${s.updated}，跳过 ${s.skipped}，失败 ${s.failed}`,
      '导入完成',
      { type: 'success' }
    )
    bulkVisible.value = false
    bulkRaw.value = ''
    currentTable.value = bulk.tableName
    await loadTables()
  } finally {
    bulkSaving.value = false
  }
}

async function onReloadCache() {
  await slotLookupApi.reload()
  ElMessage.success('段位映射缓存已热刷')
}

onMounted(loadTables)
</script>

<style scoped lang="scss">
.admin-page { padding: 16px 20px; }
.toolbar { display: flex; align-items: center; gap: 8px; margin-bottom: 12px; }
.pager { margin-top: 12px; display: flex; justify-content: flex-end; }
.left-card { min-height: 400px; }
.table-list { max-height: 60vh; overflow-y: auto; }
.table-item {
  padding: 6px 10px;
  font-size: 12px;
  cursor: pointer;
  border-radius: 4px;
  margin-bottom: 2px;
  transition: background 0.15s;
  &:hover { background: #f0f5ff; }
  &.active { background: #ecf5ff; color: #409eff; font-weight: 600; }
}
</style>
