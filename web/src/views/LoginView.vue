<template>
  <div class="login-page">
    <div class="login-card">
      <div class="login-intro">
        <h1>乡镇负责人计提测算系统</h1>
        <p>目标在线录入 · Excel 拖入解析 · 规则配置化计提 · 结果一键导出</p>
        <ul>
          <li><span class="dot">1</span><span>分公司录入/拖入本单位目标，默认当前考核期间</span></li>
          <li><span class="dot">2</span><span>市公司管理员统一导入完成值，上传即自动测算</span></li>
          <li><span class="dot">3</span><span>规则支持阶梯、封顶、保底、否决项与多版本生效</span></li>
          <li><span class="dot">4</span><span>结果留痕，含命中档位与计算过程明细</span></li>
        </ul>
      </div>

      <div class="login-form">
        <h2>账号登录</h2>
        <p class="muted" style="margin:0 0 6px;font-size:12.5px">选择角色账号，初始密码由管理员在部署时设置</p>

        <div class="role-list">
          <div
            v-for="acc in accounts"
            :key="acc.username"
            class="role-item"
            :class="{ active: form.username === acc.username }"
            @click="form.username = acc.username"
          >
            <div class="avatar">{{ acc.real_name.replace(/\s/g, '').slice(0, 1) }}</div>
            <div style="flex:1">
              <div class="r-name">{{ acc.real_name }} · {{ acc.role_name }}</div>
              <div class="r-desc">{{ acc.desc }}</div>
            </div>
            <el-icon v-if="form.username === acc.username" color="#1f6feb"><CircleCheckFilled /></el-icon>
          </div>
        </div>

        <el-form :model="form" @submit.prevent="submit">
          <el-form-item>
            <el-input v-model="form.username" placeholder="登录账号" :prefix-icon="User" />
          </el-form-item>
          <el-form-item>
            <el-input v-model="form.password" type="password" show-password placeholder="登录密码" :prefix-icon="Lock" />
          </el-form-item>
          <el-button type="primary" size="large" style="width:100%" :loading="loading" @click="submit">
            登 录
          </el-button>
        </el-form>

        <p class="muted" style="font-size:12px;margin-top:16px;line-height:1.7">
          后端服务：Spring Boot + MySQL，登录成功后由服务端签发令牌并校验角色与数据范围。
        </p>
      </div>
    </div>
  </div>
</template>

<script setup>
import { reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { User, Lock } from '@element-plus/icons-vue'
import { login, authState } from '../store/auth'

const route = useRoute()
const router = useRouter()
const loading = ref(false)

const roleName = { SYS_ADMIN: '系统管理员', CITY_ADMIN: '市公司管理员', BRANCH_USER: '分公司用户' }
const descMap = {
  admin: '维护规则、基础数据、用户与权限，可查看全部数据',
  city: '统一导入完成值，查看全量目标与计提结果',
  bf01: '录入/拖入本单位目标，查看本单位结果'
}

const accounts = [
  { username: 'admin', real_name: '示例管理员', role_name: roleName.SYS_ADMIN, desc: descMap.admin },
  { username: 'city', real_name: '示例市管', role_name: roleName.CITY_ADMIN, desc: descMap.city },
  { username: 'bf01', real_name: '示例负责人01', role_name: roleName.BRANCH_USER, desc: descMap.bf01 }
]

const form = reactive({ username: 'city', password: '' })

async function submit() {
  if (!form.username) {
    ElMessage.warning('请选择或输入登录账号')
    return
  }
  loading.value = true
  try {
    await login(form.username, form.password)
    ElMessage.success(`欢迎回来，${authState.user.real_name}`)
    router.replace(route.query.redirect || '/dashboard')
  } catch (e) {
    ElMessage.error(e.message || '登录失败')
  } finally {
    loading.value = false
  }
}

if (authState.user) router.replace('/dashboard')
</script>
