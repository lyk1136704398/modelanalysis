<template>
  <el-container class="app-shell">
    <el-aside :width="collapsed ? '64px' : '220px'" class="aside">
      <div class="brand">
        <span v-if="!collapsed">📦 ModelAnalysis</span>
        <span v-else>📦</span>
      </div>
      <el-menu
        :default-active="route.path"
        :default-openeds="['admin']"
        :collapse="collapsed"
        background-color="#1f2329"
        text-color="#c0c4cc"
        active-text-color="#409eff"
        router
      >
        <template v-for="item in topMenu" :key="item.path">
          <el-menu-item :index="item.path">
            <component :is="item.icon" v-if="item.icon" class="menu-icon" />
            <template #title>{{ item.title }}</template>
          </el-menu-item>
        </template>

        <el-sub-menu v-if="adminMenu.length > 0" index="admin">
          <template #title>
            <IconSetting class="menu-icon" />
            <span>系统管理</span>
          </template>
          <el-menu-item v-for="item in adminMenu" :key="item.path" :index="item.path">
            <component :is="item.icon" v-if="item.icon" class="menu-icon" />
            <template #title>{{ item.title }}</template>
          </el-menu-item>
        </el-sub-menu>
      </el-menu>
    </el-aside>

    <el-container>
      <el-header class="header">
        <div class="flex-row flex-grow">
          <el-button text :icon="collapsed ? IconExpand : IconFold" @click="collapsed = !collapsed" />
          <el-breadcrumb separator="/" class="crumbs">
            <el-breadcrumb-item :to="{ path: '/' }">首页</el-breadcrumb-item>
            <el-breadcrumb-item>{{ route.meta?.title || '' }}</el-breadcrumb-item>
          </el-breadcrumb>
        </div>
        <div class="flex-row">
          <el-tag size="small" type="info" class="mono">{{ userStore.username || '-' }}</el-tag>
          <el-dropdown trigger="click" @command="onMenu">
            <span class="user-avatar">
              <el-avatar :size="28" :icon="IconUser" />
              <el-icon class="dropdown-arrow"><IconArrowDown /></el-icon>
            </span>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item command="logout">
                  <el-icon><IconSwitchButton /></el-icon> 退出登录
                </el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
        </div>
      </el-header>

      <el-main class="main">
        <RouterView />
      </el-main>
    </el-container>
  </el-container>
</template>

<script setup lang="ts">
import { computed, ref } from 'vue'
import { RouterView, useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  Expand as IconExpand,
  Fold as IconFold,
  User as IconUser,
  ArrowDown as IconArrowDown,
  SwitchButton as IconSwitchButton,
  Odometer as IconOdometer,
  MagicStick as IconMagicStick,
  Connection as IconConnection,
  Setting as IconSetting,
  Files as IconFiles,
  Grid as IconGrid,
  Collection as IconCollection,
  SetUp as IconSetUp,
  Reading as IconReading,
  Brush as IconBrush,
  Medal as IconMedal,
  Cpu as IconCpu,
  Star as IconStar
} from '@element-plus/icons-vue'
import { useUserStore } from '@/store/user'
import { routes } from '@/router'

const route = useRoute()
const router = useRouter()
const userStore = useUserStore()
const collapsed = ref(false)

const iconMap: Record<string, unknown> = {
  IconOdometer,
  IconMagicStick,
  IconConnection,
  IconFiles,
  IconGrid,
  IconCollection,
  IconSetUp,
  IconReading,
  IconBrush,
  IconMedal,
  IconCpu,
  IconStar
}

interface MenuEntry {
  path: string
  title: string
  icon: unknown
  group?: string
}

const allMenu = computed<MenuEntry[]>(() => {
  const root = routes.find((r) => r.path === '/')
  return (root?.children || []).map((c) => ({
    path: '/' + c.path,
    title: c.meta?.title as string,
    icon: iconMap[(c.meta?.icon as string) || ''] || null,
    group: c.meta?.group as string | undefined
  }))
})

const topMenu = computed(() => allMenu.value.filter((m) => !m.group))
const adminMenu = computed(() => allMenu.value.filter((m) => m.group === 'admin'))

async function onMenu(cmd: string) {
  if (cmd === 'logout') {
    try {
      await ElMessageBox.confirm('确定退出登录？', '提示', { type: 'warning' })
      await userStore.logout()
      ElMessage.success('已退出')
      router.replace('/login')
    } catch {
      /* canceled */
    }
  }
}
</script>

<style scoped lang="scss">
.app-shell {
  height: 100vh;
}
.aside {
  background: #1f2329;
  transition: width 0.2s;
  overflow-x: hidden;
}
.brand {
  height: 60px;
  display: flex;
  align-items: center;
  justify-content: center;
  color: #fff;
  font-weight: 600;
  letter-spacing: 1px;
}
.menu-icon {
  width: 18px;
  height: 18px;
  margin-right: 6px;
}
.header {
  background: #fff;
  border-bottom: 1px solid #ebeef5;
  display: flex;
  align-items: center;
  justify-content: space-between;
  height: 56px;
  padding: 0 16px;
}
.crumbs {
  margin-left: 12px;
}
.user-avatar {
  display: flex;
  align-items: center;
  cursor: pointer;
  margin-left: 12px;
  gap: 4px;
}
.main {
  background: #f4f6f9;
  padding: 0;
}
.dropdown-arrow {
  font-size: 12px;
}
</style>
