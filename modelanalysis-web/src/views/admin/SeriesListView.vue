<template>
  <div class="page-container admin-page">
    <el-card shadow="never">
      <template #header>
        <div class="flex-row">
          <span class="flex-grow">📚 系列管理</span>
          <el-button type="primary" :icon="IconPlus" @click="openCreate">新建系列</el-button>
        </div>
      </template>

      <div class="toolbar">
        <el-select
          v-model="filter.brandCode"
          placeholder="品牌"
          clearable
          style="width: 180px"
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
          v-model="filter.deviceTypeCode"
          placeholder="设备类型"
          clearable
          style="width: 180px"
          @change="reload"
        >
          <el-option
            v-for="d in classifies"
            :key="d.id"
            :label="d.name"
            :value="d.id"
          />
        </el-select>
        <el-input
          v-model="query.keyword"
          placeholder="按系列编码 / 中英文名搜索"
          clearable
          style="width: 240px"
          @keyup.enter="reload"
          @clear="reload"
        />
        <el-button :icon="IconSearch" @click="reload">查询</el-button>
        <el-button :icon="IconRefresh" @click="reload">刷新</el-button>
      </div>

      <el-table :data="rows" v-loading="loading" border stripe size="small">
        <el-table-column prop="seriesCode" label="系列编码" width="160" class-name="mono" />
        <el-table-column prop="brandCode" label="品牌" width="140" :formatter="brandFormatter" />
        <el-table-column prop="deviceTypeCode" label="设备类型" width="140" :formatter="deviceTypeFormatter" />
        <el-table-column prop="seriesNameCn" label="中文名" min-width="140" />
        <el-table-column prop="seriesNameEn" label="英文名" min-width="140" />
        <el-table-column label="大小写敏感" width="110">
          <template #default="{ row }">
            <el-tag :type="row.caseSensitive === 1 ? 'warning' : 'info'" size="small">
              {{ row.caseSensitive === 1 ? '是' : '否' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="aliases" label="别名" min-width="180" show-overflow-tooltip />
        <el-table-column prop="remark" label="备注" min-width="160" show-overflow-tooltip />
        <el-table-column label="状态" width="80">
          <template #default="{ row }">
            <el-tag :type="row.status === 1 ? 'success' : 'info'" size="small">
              {{ row.status === 1 ? '启用' : '停用' }}
            </el-tag>
          </template>
        </el-table-column>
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

    <el-dialog v-model="dialogVisible" :title="editing.id ? '编辑系列' : '新建系列'" width="560px">
      <el-form :model="editing" label-width="110px">
        <el-form-item label="系列编码" required>
          <el-input v-model="editing.seriesCode" :disabled="!!editing.id" placeholder="例：iC65 / SJ200" />
        </el-form-item>
        <el-form-item label="品牌" required>
          <el-select v-model="editing.brandCode" placeholder="选择品牌" filterable>
            <el-option
              v-for="b in brands"
              :key="b.brandCode"
              :label="`${b.brandNameCn || b.brandCode}　(${b.brandCode})`"
              :value="b.brandCode"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="设备类型" required>
          <el-select v-model="editing.deviceTypeCode" placeholder="选择设备类型" filterable>
            <el-option
              v-for="d in classifies"
              :key="d.id"
              :label="d.name"
              :value="d.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="中文名">
          <el-input v-model="editing.seriesNameCn" />
        </el-form-item>
        <el-form-item label="英文名">
          <el-input v-model="editing.seriesNameEn" />
        </el-form-item>
        <el-form-item label="大小写敏感">
          <el-switch v-model="editing.caseSensitive" :active-value="1" :inactive-value="0" />
          <span class="text-muted" style="margin-left: 8px; font-size: 12px">
            iC65 / NXC 等保留大小写的系列请打开
          </span>
        </el-form-item>
        <el-form-item label="别名">
          <el-input
            v-model="editing.aliases"
            type="textarea"
            :rows="2"
            placeholder='例：["IC65","ic65"]（JSON 数组，可以留空）'
          />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="editing.remark" type="textarea" :rows="2" />
        </el-form-item>
        <el-form-item label="状态">
          <el-switch v-model="editing.status" :active-value="1" :inactive-value="0" />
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
import { seriesApi, type DictSeries } from '@/api/admin/series'
import { brandApi, type DictBrand } from '@/api/admin/brand'
import { classifyApi, type StandardClassify } from '@/api/admin/classify'

const loading = ref(false)
const saving = ref(false)
const rows = ref<DictSeries[]>([])
const total = ref(0)
const brands = ref<DictBrand[]>([])
const classifies = ref<StandardClassify[]>([])

const filter = reactive({ brandCode: '', deviceTypeCode: '' })
const query = reactive({ page: 1, size: 20, keyword: '' })

const dialogVisible = ref(false)
const editing = reactive<DictSeries>(emptyOne())

function emptyOne(): DictSeries {
  return {
    seriesCode: '',
    brandCode: '',
    deviceTypeCode: '',
    seriesNameCn: '',
    seriesNameEn: '',
    caseSensitive: 0,
    aliases: '',
    remark: '',
    status: 1
  }
}

async function reload() {
  loading.value = true
  try {
    const r = await seriesApi.page({
      page: query.page,
      size: query.size,
      keyword: query.keyword,
      brandCode: filter.brandCode,
      deviceTypeCode: filter.deviceTypeCode
    })
    rows.value = r.data!.records
    total.value = r.data!.total
  } finally {
    loading.value = false
  }
}

async function loadDicts() {
  const [b, d] = await Promise.all([brandApi.list(), classifyApi.list()])
  brands.value = b.data || []
  classifies.value = d.data || []
}

function brandFormatter(_row: DictSeries, _col: unknown, code: string) {
  if (!code) return '-'
  const b = brands.value.find((x) => x.brandCode === code)
  return b?.brandNameCn ? `${b.brandNameCn}（${code}）` : code
}

function deviceTypeFormatter(_row: DictSeries, _col: unknown, code: string) {
  if (!code) return '-'
  const d = classifies.value.find((x) => x.id === code)
  return d?.name ? `${d.name}` : code
}

function openCreate() {
  Object.assign(editing, emptyOne())
  dialogVisible.value = true
}

function openEdit(row: DictSeries) {
  Object.assign(editing, row)
  dialogVisible.value = true
}

async function onSave() {
  if (!editing.seriesCode || !editing.brandCode || !editing.deviceTypeCode) {
    ElMessage.warning('系列编码 / 品牌 / 设备类型都是必填项')
    return
  }
  saving.value = true
  try {
    if (editing.id) {
      await seriesApi.update(editing.id, editing)
    } else {
      await seriesApi.create(editing)
    }
    ElMessage.success('保存成功')
    dialogVisible.value = false
    reload()
  } finally {
    saving.value = false
  }
}

async function onDelete(row: DictSeries) {
  if (!row.id) return
  await seriesApi.remove(row.id)
  ElMessage.success('已删除')
  reload()
}

onMounted(async () => {
  await loadDicts()
  reload()
})
</script>

<style scoped lang="scss">
.admin-page { padding: 16px 20px; }
.toolbar { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; margin-bottom: 12px; }
.pager { margin-top: 12px; display: flex; justify-content: flex-end; }
</style>
