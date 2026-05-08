<template>
  <div class="login-bg">
    <el-card class="login-card" shadow="always">
      <div class="brand-row">
        <span class="logo">📦</span>
        <div>
          <div class="brand-title">ModelAnalysis</div>
          <div class="brand-sub">型号解析平台 · 控制台</div>
        </div>
      </div>
      <el-form
        ref="formRef"
        :model="form"
        :rules="rules"
        label-position="top"
        @keyup.enter="onSubmit"
      >
        <el-form-item label="账号" prop="username">
          <el-input v-model="form.username" autocomplete="username" placeholder="请输入账号" />
        </el-form-item>
        <el-form-item label="密码" prop="password">
          <el-input
            v-model="form.password"
            type="password"
            show-password
            autocomplete="current-password"
            placeholder="请输入密码"
          />
        </el-form-item>
        <el-button type="primary" :loading="loading" class="login-btn" @click="onSubmit">登录</el-button>
      </el-form>
      <div class="hint text-muted">
        默认账号 <span class="mono">admin</span> / <span class="mono">123456</span>（W1 临时桩，W2 起接真实用户体系）
      </div>
    </el-card>
  </div>
</template>

<script setup lang="ts">
import { reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import type { FormInstance, FormRules } from 'element-plus'
import { useUserStore } from '@/store/user'

const router = useRouter()
const route = useRoute()
const userStore = useUserStore()
const loading = ref(false)
const formRef = ref<FormInstance>()

const form = reactive({
  username: 'admin',
  password: '123456'
})

const rules: FormRules = {
  username: [{ required: true, message: '请输入账号', trigger: 'blur' }],
  password: [{ required: true, message: '请输入密码', trigger: 'blur' }]
}

async function onSubmit() {
  if (!formRef.value) return
  const ok = await formRef.value.validate().catch(() => false)
  if (!ok) return
  loading.value = true
  try {
    await userStore.login(form)
    ElMessage.success('登录成功')
    const redirect = (route.query.redirect as string) || '/'
    router.replace(redirect)
  } finally {
    loading.value = false
  }
}
</script>

<style scoped lang="scss">
.login-bg {
  height: 100vh;
  width: 100vw;
  display: flex;
  align-items: center;
  justify-content: center;
  background: linear-gradient(135deg, #4f8cff 0%, #6a5acd 100%);
}
.login-card {
  width: 380px;
  border-radius: 12px;
}
.brand-row {
  display: flex;
  align-items: center;
  margin-bottom: 18px;
}
.logo {
  font-size: 36px;
  margin-right: 12px;
}
.brand-title {
  font-size: 18px;
  font-weight: 700;
  letter-spacing: 0.5px;
}
.brand-sub {
  font-size: 12px;
  color: #909399;
}
.login-btn {
  width: 100%;
  height: 40px;
  font-size: 15px;
  letter-spacing: 1px;
}
.hint {
  margin-top: 12px;
  font-size: 12px;
  text-align: center;
}
</style>
