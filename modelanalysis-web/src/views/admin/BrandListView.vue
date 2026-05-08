<template>
  <div class="page-container admin-page">
    <el-card shadow="never">
      <template #header>
        <div class="flex-row">
          <span class="flex-grow">🏷️ 品牌管理</span>
          <el-button type="primary" :icon="IconPlus" @click="openCreate">新建品牌</el-button>
        </div>
      </template>

      <div class="toolbar">
        <el-input
          v-model="query.keyword"
          placeholder="按品牌编码 / 中文名 / 英文名搜索"
          clearable
          style="width: 280px"
          @keyup.enter="reload"
          @clear="reload"
        />
        <el-button :icon="IconSearch" @click="reload">查询</el-button>
        <el-button :icon="IconRefresh" @click="reload">刷新</el-button>
      </div>

      <el-table :data="rows" v-loading="loading" border stripe size="small">
        <el-table-column prop="brandCode" label="品牌编码" width="160" class-name="mono" />
        <el-table-column prop="brandNameCn" label="中文名" min-width="140" />
        <el-table-column prop="brandNameEn" label="英文名" min-width="140" />
        <el-table-column prop="country" label="国家" width="80" />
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

    <el-dialog v-model="dialogVisible" :title="editing.id ? '编辑品牌' : '新建品牌'" width="520px">
      <el-form :model="editing" label-width="100px">
        <el-form-item label="品牌编码" required>
          <el-input v-model="editing.brandCode" :disabled="!!editing.id" placeholder="例：schneider（全小写字母）" />
        </el-form-item>
        <el-form-item label="中文名" required>
          <el-input v-model="editing.brandNameCn" placeholder="施耐德" />
        </el-form-item>
        <el-form-item label="英文名" required>
          <el-input v-model="editing.brandNameEn" placeholder="Schneider Electric" />
        </el-form-item>
        <el-form-item label="国家">
          <el-input v-model="editing.country" placeholder="FR" />
        </el-form-item>
        <el-form-item label="别名">
          <el-input
            v-model="editing.aliases"
            type="textarea"
            :rows="2"
            placeholder='例：["施耐德电气","施耐德"]（JSON 数组，可以留空）'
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
import { brandApi, type DictBrand } from '@/api/admin/brand'

const loading = ref(false)
const saving = ref(false)
const rows = ref<DictBrand[]>([])
const total = ref(0)
const query = reactive({ page: 1, size: 20, keyword: '' })

const dialogVisible = ref(false)
const editing = reactive<DictBrand>(emptyBrand())

function emptyBrand(): DictBrand {
  return {
    brandCode: '',
    brandNameCn: '',
    brandNameEn: '',
    country: '',
    aliases: '',
    remark: '',
    status: 1
  }
}

async function reload() {
  loading.value = true
  try {
    const r = await brandApi.page({ page: query.page, size: query.size, keyword: query.keyword })
    rows.value = r.data!.records
    total.value = r.data!.total
  } finally {
    loading.value = false
  }
}

function openCreate() {
  Object.assign(editing, emptyBrand())
  dialogVisible.value = true
}

function openEdit(row: DictBrand) {
  Object.assign(editing, row)
  dialogVisible.value = true
}

async function onSave() {
  if (!editing.brandCode || !editing.brandNameCn || !editing.brandNameEn) {
    ElMessage.warning('品牌编码 / 中英文名都是必填项')
    return
  }
  saving.value = true
  try {
    if (editing.id) {
      await brandApi.update(editing.id, editing)
    } else {
      await brandApi.create(editing)
    }
    ElMessage.success('保存成功')
    dialogVisible.value = false
    reload()
  } finally {
    saving.value = false
  }
}

async function onDelete(row: DictBrand) {
  if (!row.id) return
  await brandApi.remove(row.id)
  ElMessage.success('已删除')
  reload()
}

onMounted(reload)
</script>

<style scoped lang="scss">
.admin-page {
  padding: 16px 20px;
}
.toolbar {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 12px;
}
.pager {
  margin-top: 12px;
  display: flex;
  justify-content: flex-end;
}
</style>
