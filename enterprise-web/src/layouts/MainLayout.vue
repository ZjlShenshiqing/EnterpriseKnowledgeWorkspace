<template>
  <div style="height:100vh;display:flex;overflow:hidden">
    <!-- Feishu Style Sidebar -->
    <div class="sidebar-container">
      <div style="padding:12px 16px;">
        <div style="display:flex;align-items:center;gap:10px;margin-bottom:12px;">
          <BrandLogo variant="gradient-ring" />
          <span style="color:#1f2937;font-size:15px;font-weight:600">企业工作平台</span>
        </div>

        <!-- Search Box -->
        <div class="search-box">
          <el-icon size="16" color="#9ca3af"><Search /></el-icon>
          <input type="text" placeholder="搜索" class="search-input" />
        </div>
      </div>

      <!-- Navigation -->
      <div style="flex:1;overflow-y:auto;padding:0 12px;">
        <div v-for="item in navItems" :key="item.path" @click="$router.push(item.path)"
          class="nav-item"
          :class="{ 'nav-item-active': isActive(item.path) }">
          <el-icon :size="18"><component :is="item.icon" /></el-icon>
          <span>{{ item.label }}</span>
        </div>
        
        <template v-if="canAccessAdmin">
          <div style="margin:12px 0;border-top:1px solid #f3f4f6;"></div>

          <div @click="$router.push('/admin')"
            class="nav-item"
            :class="{ 'nav-item-active': isAdminActive }">
            <el-icon :size="18"><Setting /></el-icon>
            <span>管理后台</span>
          </div>
        </template>
      </div>

      <!-- User Area -->
      <div style="padding:12px;">
        <el-dropdown trigger="click" @command="handleCommand" style="width:100%">
          <div class="user-item">
            <div class="user-avatar">
              {{ userName.charAt(0) }}
            </div>
            <div style="flex:1;display:flex;flex-direction:column;">
              <span style="font-size:13px;color:#1f2937;font-weight:500;">{{ userName }}</span>
              <span style="font-size:12px;color:#9ca3af;">{{ userRoleLabel }}</span>
            </div>
          </div>
          <template #dropdown><el-dropdown-menu><el-dropdown-item command="logout">退出登录</el-dropdown-item></el-dropdown-menu></template>
        </el-dropdown>
      </div>
    </div>

    <!-- Main Area -->
    <div style="flex:1;display:flex;flex-direction:column;background:#fff;overflow:hidden;min-width:0;box-shadow:-2px 0 8px rgba(0,0,0,0.04);">
      <div class="main-header" :class="{ 'main-header--chat': isChatPage }">
        <div v-if="isChatPage" class="main-header-left">
          <button class="header-btn" title="历史对话" @click="openChatHistory">
            <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2">
              <rect x="3" y="3" width="18" height="18" rx="2"/>
              <path d="M9 3v18"/>
            </svg>
          </button>
        </div>
        <div class="main-header-title">{{ title }}</div>
        <div class="main-header-actions">
          <button class="header-btn" title="上传文件" @click="handleHeaderUpload">
            <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2">
              <path d="M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4"/>
              <polyline points="17 8 12 3 7 8"/>
              <line x1="12" y1="3" x2="12" y2="15"/>
            </svg>
          </button>
          <el-popover v-model:visible="notificationsOpen" placement="bottom-end" :width="340" trigger="click" @show="loadNotifications">
            <template #reference>
              <el-badge :value="unread + meetingUnread" :max="99" :hidden="unread + meetingUnread <= 0">
                <button class="header-btn" title="通知">
                  <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2">
                    <path d="M18 8A6 6 0 0 0 6 8c0 7-3 9-3 9h18s-3-2-3-9"/>
                    <path d="M13.73 21a2 2 0 0 1-3.46 0"/>
                  </svg>
                </button>
              </el-badge>
            </template>
            <div class="notification-title">通知 <span v-if="meetingUnread">{{ meetingUnread }} 条未读</span></div>
            <div v-if="notificationError" class="notification-empty">通知加载失败，请稍后重试</div>
            <div v-else-if="!meetingNotifications.length" class="notification-empty">暂无会议通知</div>
            <div v-else class="notification-list">
              <button v-for="item in meetingNotifications" :key="item.id" class="notification-item" @click="openMeetingNotification(item)">
                <span class="notification-dot" :class="{ read: item.isRead }"></span>
                <span><strong>{{ item.title }}</strong><span class="notification-content">{{ item.content }}</span></span>
              </button>
            </div>
            <button class="notification-chat" @click="notificationsOpen = false; router.push('/chats')">即时通讯 <span v-if="unread">({{ unread }} 条未读)</span></button>
          </el-popover>
          <el-dropdown trigger="click" @command="handleMoreCommand">
            <button class="header-btn" title="更多">
              <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2">
                <circle cx="12" cy="12" r="1"/>
                <circle cx="19" cy="12" r="1"/>
                <circle cx="5" cy="12" r="1"/>
              </svg>
            </button>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item command="announcements">公告通知</el-dropdown-item>
                <el-dropdown-item command="chats">即时通讯</el-dropdown-item>
                <el-dropdown-item v-if="canAccessAdmin" command="admin">管理后台</el-dropdown-item>
                <el-dropdown-item divided command="logout">退出登录</el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
        </div>
      </div>
      <div
        :style="mainContentWrapStyle"
        class="main-content-wrap"
        :class="{ 'main-content-chat': isFullBleedPage }"
      >
        <div class="main-content-inner">
          <router-view v-slot="{ Component }">
            <transition name="page-fade" mode="out-in">
              <keep-alive include="Chat"><component :is="Component" /></keep-alive>
            </transition>
          </router-view>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup>
import { computed, ref, onMounted, onUnmounted, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Search } from '@element-plus/icons-vue'
import { isAdminUser, readStoredAuth, getChatUnreadCount, getAuthHeaders, logout as doLogout } from '../api/index.js'
import BrandLogo from '../components/BrandLogo.vue'

const route = useRoute()
const router = useRouter()
const unread = ref(0)
const meetingUnread = ref(0)
const meetingNotifications = ref([])
const notificationsOpen = ref(false)
const notificationError = ref(false)
const title = computed(() => route.meta?.title || '工作台')

/**
 * 智能对话、即时通讯等页铺满主内容区（无灰边）；其它页保持原有内边距。
 */
const isFullBleedPage = computed(() => ['/chat', '/chats', '/contacts', '/documents'].includes(route.path))

const isChatPage = computed(() => route.path === '/chat')

const mainContentWrapStyle = computed(() => {
  if (isFullBleedPage.value) {
    return {
      flex: '1',
      minHeight: '0',
      overflow: 'hidden',
      padding: '0',
      background: '#fff',
      display: 'flex',
      flexDirection: 'column',
    }
  }
  return {
    flex: '1',
    overflowY: 'auto',
    padding: '20px',
    background: '#f5f6f8',
  }
})
const userName = computed(() => {
  try {
    const user = readStoredAuth().user
    return user.realName || user.username || '用户'
  } catch {
    return '用户'
  }
})

const canAccessAdmin = computed(() => isAdminUser())
const userRoleLabel = computed(() => (canAccessAdmin.value ? '管理员' : '普通用户'))

const navItems = [
  { path: '/', icon: 'HomeFilled', label: '工作台' },
  { path: '/chat', icon: 'ChatDotRound', label: '智能对话' },
  { path: '/documents', icon: 'Document', label: '文档协作' },
  { path: '/chats', icon: 'ChatLineSquare', label: '即时通讯' },
  { path: '/contacts', icon: 'User', label: '通讯录' },
  { path: '/meetings', icon: 'Calendar', label: '会议预约' },
  { path: '/todos', icon: 'List', label: '我的待办' },
  { path: '/tasks', icon: 'Aim', label: '任务协同' },
  { path: '/approvals', icon: 'Checked', label: '流程审批' },
  { path: '/notifications', icon: 'Bell', label: '公告通知' },
]

const isAdminActive = computed(() => route.path.startsWith('/admin'))

let unreadTimer = null

async function refreshUnread() {
  unread.value = await getChatUnreadCount()
  await loadNotifications()
}

async function loadNotifications() {
  try {
    const response = await fetch('/api/notifications', { headers: getAuthHeaders() })
    const result = await response.json()
    if (!response.ok || String(result.code) !== '200') throw new Error('通知获取失败')
    meetingNotifications.value = result.data?.items || []
    meetingUnread.value = Number(result.data?.unread || 0)
    notificationError.value = false
  } catch {
    notificationError.value = true
  }
}

async function openMeetingNotification(item) {
  try {
    const response = await fetch(`/api/notifications/${encodeURIComponent(item.id)}/read`, {
      method: 'POST', headers: getAuthHeaders()
    })
    const result = await response.json()
    if (!response.ok || String(result.code) !== '200') throw new Error('标记已读失败')
    await loadNotifications()
    notificationsOpen.value = false
    await router.push('/meetings')
  } catch {
    notificationError.value = true
  }
}

/**
 * 顶栏上传：智能对话页触发附件上传；管理员跳转知识库文档上传；其余用户进入智能对话并打开上传。
 */
function openChatHistory() {
  window.dispatchEvent(new CustomEvent('chat:open-history'))
}

function handleHeaderUpload() {
  if (route.path === '/chat') {
    window.dispatchEvent(new CustomEvent('chat:trigger-upload'))
    return
  }
  if (canAccessAdmin.value) {
    router.push({ path: '/admin/documents', query: { upload: '1' } })
    return
  }
  router.push('/chat').then(() => {
    setTimeout(() => window.dispatchEvent(new CustomEvent('chat:trigger-upload')), 150)
  })
}

function handleMoreCommand(cmd) {
  if (cmd === 'announcements') router.push('/notifications')
  else if (cmd === 'chats') router.push('/chats')
  else if (cmd === 'admin') router.push('/admin')
  else if (cmd === 'logout') handleCommand('logout')
}

/**
 * 高亮当前菜单：不能用 startsWith 单独判断，否则 /chats 会匹配 /chat，两个菜单同时高亮。
 */
function isActive(path) {
  const p = route.path
  if (path === '/') {
    return p === '/' || p === ''
  }
  return p === path || p.startsWith(path + '/')
}

async function handleCommand(cmd) {
  if (cmd === 'logout') {
    await doLogout()
  }
}

watch(() => route.path, () => {
  refreshUnread()
})

onMounted(() => {
  refreshUnread()
  window.addEventListener('meeting:created', loadNotifications)
  unreadTimer = setInterval(refreshUnread, 60000)
})

onUnmounted(() => {
  window.removeEventListener('meeting:created', loadNotifications)
  if (unreadTimer) clearInterval(unreadTimer)
})
</script>

<style>
.notification-title { display: flex; justify-content: space-between; font-weight: 600; padding: 4px 4px 10px; }
.notification-title span { color: #6b7280; font-size: 12px; font-weight: 400; }
.notification-empty { padding: 24px 4px; text-align: center; color: #909399; }
.notification-list { max-height: 300px; overflow-y: auto; }
.notification-item { display: flex; gap: 10px; width: 100%; padding: 10px 4px; text-align: left; background: none; border: 0; cursor: pointer; }
.notification-item:hover { background: #f5f7fa; }
.notification-dot { width: 7px; height: 7px; margin-top: 6px; border-radius: 50%; background: #f56c6c; flex-shrink: 0; }
.notification-dot.read { background: transparent; }
.notification-content { display: block; margin-top: 4px; color: #606266; line-height: 1.5; overflow-wrap: anywhere; }
.notification-chat { width: 100%; padding: 10px 4px 2px; text-align: left; color: #409eff; background: none; border: 0; border-top: 1px solid #ebeef5; cursor: pointer; }
.sidebar-container {
  width: 230px;
  background: linear-gradient(180deg, #fff1f2 0%, #ecfdf5 100%);
  display: flex;
  flex-direction: column;
  flex-shrink: 0;
  border-right: 1px solid #f3f4f6;
}

.search-box {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 8px 12px;
  background: #fff;
  border: 1px solid #e5e7eb;
  border-radius: 10px;
  transition: all 0.2s ease;
}

.search-box:focus-within {
  border-color: #c084fc;
  box-shadow: 0 0 0 3px rgba(192, 132, 252, 0.1);
}

.search-input {
  flex: 1;
  border: none;
  outline: none;
  font-size: 13px;
  background: transparent;
  color: #374151;
}

.search-input::placeholder {
  color: #9ca3af;
}

.nav-item {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 9px 12px;
  margin-bottom: 4px;
  border-radius: 10px;
  cursor: pointer;
  font-size: 14px;
  transition: all 0.15s ease;
  color: #6b7280;
}

.nav-item:hover {
  background: rgba(0, 0, 0, 0.03);
  color: #374151;
}

.nav-item-active {
  background: #fff;
  border: 1px solid #e5e7eb;
  color: #1f2937;
  font-weight: 500;
}

.nav-item-active:hover {
  background: #fff;
}

.user-item {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 8px 10px;
  cursor: pointer;
  border-radius: 10px;
  transition: all 0.15s ease;
}

.user-item:hover {
  background: rgba(0, 0, 0, 0.03);
}

.user-avatar {
  width: 32px;
  height: 32px;
  border-radius: 8px;
  background: linear-gradient(135deg, #ff6b9d 0%, #c084fc 100%);
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 13px;
  font-weight: 600;
  color: #fff;
}

.main-header {
  height: 52px;
  background: #fff;
  border-bottom: 1px solid #f3f4f6;
  display: flex;
  align-items: center;
  padding: 0 20px;
  flex-shrink: 0;
}

.main-header-title {
  font-size: 15px;
  font-weight: 600;
  color: #1f2937;
}

.main-header-actions {
  margin-left: auto;
  display: flex;
  align-items: center;
  gap: 12px;
}

.main-header--chat {
  display: grid;
  grid-template-columns: 1fr auto 1fr;
  align-items: center;
  gap: 12px;
}

.main-header--chat .main-header-left {
  justify-self: start;
}

.main-header--chat .main-header-title {
  justify-self: center;
  text-align: center;
  font-size: 16px;
  color: #202123;
}

.main-header--chat .main-header-actions {
  justify-self: end;
  margin-left: 0;
}

.header-btn {
  width: 32px;
  height: 32px;
  border-radius: 8px;
  border: none;
  background: transparent;
  color: #6b7280;
  cursor: pointer;
  display: flex;
  align-items: center;
  justify-content: center;
  transition: all 0.2s ease;
}

.header-btn:hover {
  background: #f3f4f6;
  color: #374151;
}

/**
 * 智能对话等页需要子根节点占满高度时，由该内层承担 flex 子项，避免 router-view / transition 打断高度链。
 */
.main-content-inner {
  flex: 1;
  min-height: 0;
  min-width: 0;
  display: flex;
  flex-direction: column;
}

.page-fade-enter-active { transition: opacity .2s ease, transform .2s ease; }
.page-fade-leave-active { transition: opacity .12s ease; }
.page-fade-enter-from { opacity:0; transform:translateY(4px); }
.page-fade-leave-to { opacity:0; }
</style>
