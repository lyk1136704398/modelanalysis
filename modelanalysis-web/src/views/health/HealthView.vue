<template>
  <div class="page-container">
    <el-row :gutter="16">
      <el-col :span="8">
        <el-card shadow="hover">
          <template #header>
            <div class="flex-row">
              <span class="flex-grow">🤖 LLM Ping（千问 / DashScope）</span>
              <el-button type="primary" size="small" :loading="loading.llm" @click="runLlm">运行</el-button>
            </div>
          </template>
          <el-descriptions :column="1" border size="small">
            <el-descriptions-item label="模型">{{ llm?.model || '-' }}</el-descriptions-item>
            <el-descriptions-item label="API Key 已配置">{{ llm?.apiKeyConfigured ?? '-' }}</el-descriptions-item>
            <el-descriptions-item label="状态">
              <el-tag :type="llmTagType">{{ llm?.status || '-' }}</el-tag>
            </el-descriptions-item>
            <el-descriptions-item label="响应文本">
              <span class="mono">{{ llm?.rawText || '-' }}</span>
            </el-descriptions-item>
            <el-descriptions-item label="Latency">{{ llm?.latencyMs ?? '-' }} ms</el-descriptions-item>
            <el-descriptions-item label="Tokens">
              in {{ llm?.inputTokens ?? '-' }} / out {{ llm?.outputTokens ?? '-' }}
            </el-descriptions-item>
            <el-descriptions-item v-if="llm?.hint" label="提示">
              <span class="text-muted">{{ llm.hint }}</span>
            </el-descriptions-item>
          </el-descriptions>
        </el-card>
      </el-col>

      <el-col :span="8">
        <el-card shadow="hover">
          <template #header>
            <div class="flex-row">
              <span class="flex-grow">🧬 Embedding（text-embedding-v3）</span>
              <el-button type="primary" size="small" :loading="loading.emb" @click="runEmb">运行</el-button>
            </div>
          </template>
          <el-descriptions :column="1" border size="small">
            <el-descriptions-item label="模型">{{ emb?.model || '-' }}</el-descriptions-item>
            <el-descriptions-item label="维度（配置）">{{ emb?.dim || '-' }}</el-descriptions-item>
            <el-descriptions-item label="实际返回维度">{{ emb?.realDim ?? '-' }}</el-descriptions-item>
            <el-descriptions-item label="状态">
              <el-tag :type="embTagType">{{ emb?.status || '-' }}</el-tag>
            </el-descriptions-item>
            <el-descriptions-item label="样本数">{{ emb?.count ?? '-' }}</el-descriptions-item>
            <el-descriptions-item label="Latency">{{ emb?.latencyMs ?? '-' }} ms</el-descriptions-item>
          </el-descriptions>
        </el-card>
      </el-col>

      <el-col :span="8">
        <el-card shadow="hover">
          <template #header>
            <div class="flex-row">
              <span class="flex-grow">🧊 Redis Cache Ping</span>
              <el-button type="primary" size="small" :loading="loading.cache" @click="runCache">运行</el-button>
            </div>
          </template>
          <el-descriptions :column="1" border size="small">
            <el-descriptions-item label="写入时间戳">{{ cache?.written ?? '-' }}</el-descriptions-item>
            <el-descriptions-item label="读取时间戳">{{ cache?.readBack ?? '-' }}</el-descriptions-item>
            <el-descriptions-item label="结果">
              <el-tag :type="cache?.ok ? 'success' : 'danger'">
                {{ cache?.ok ? 'OK' : (cache === null ? '-' : 'FAIL') }}
              </el-tag>
            </el-descriptions-item>
          </el-descriptions>
        </el-card>
      </el-col>
    </el-row>
  </div>
</template>

<script setup lang="ts">
import { computed, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { apiCachePing, apiLlmEmbed, apiLlmPing, type CachePingResp, type LlmEmbedResp, type LlmPingResp } from '@/api/health'

const llm = ref<LlmPingResp | null>(null)
const emb = ref<LlmEmbedResp | null>(null)
const cache = ref<CachePingResp | null>(null)
const loading = reactive({ llm: false, emb: false, cache: false })

const llmTagType = computed(() => {
  const s = llm.value?.status
  if (s === 'ok') return 'success'
  if (s === 'skipped') return 'warning'
  return 'info'
})
const embTagType = computed(() => {
  const s = emb.value?.status
  if (s === 'ok') return 'success'
  if (s === 'skipped') return 'warning'
  return 'info'
})

async function runLlm() {
  loading.llm = true
  try {
    const resp = await apiLlmPing()
    llm.value = resp.data!
    ElMessage.success('LLM ping 完成')
  } catch (e) {
    /* http 拦截器已处理消息 */
  } finally {
    loading.llm = false
  }
}

async function runEmb() {
  loading.emb = true
  try {
    const resp = await apiLlmEmbed()
    emb.value = resp.data!
    ElMessage.success('Embedding ping 完成')
  } catch (e) {
    /* */
  } finally {
    loading.emb = false
  }
}

async function runCache() {
  loading.cache = true
  try {
    const resp = await apiCachePing()
    cache.value = resp.data!
    ElMessage.success('Cache ping 完成')
  } catch (e) {
    /* */
  } finally {
    loading.cache = false
  }
}
</script>
