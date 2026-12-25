<template>
  <div class="page">
    <div class="page-head">
      <div>
        <h1 class="page-title">用户与权限</h1>
        <p class="page-desc">角色决定菜单可见范围与操作权限，数据范围控制可访问的单位数据（全部 / 本单位）。</p>
      </div>
    </div>

    <div class="card">
      <el-tabs v-model="tab" style="padding:0 18px">
        <el-tab-pane label="用户管理" name="user">
          <div class="toolbar" style="margin-bottom:12px">
            <span class="muted" style="font-size:12.5px">共 {{ users.length }} 个账号</span>
            <div class="spacer"></div>
            <el-button type="primary" size="small" :icon="Plus" @click="openUser()">新增用户</el-button>
          </div>
          <el-table :data="users" stripe size="small">
            <el-table-column prop="username" label="登录账号" width="130" />
            <el-table-column prop="real_name" label="姓名" width="120" />
            <el-table-column label="角色" width="150">
              <template #default="{ row }">
                <el-tag size="small" :type="roleTag(row.role_code)" effect="plain">{{ roleName(row.role_code) }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column label="所属单位" width="150">
              <template #default="{ row }">{{ branchOf(row.branch_id) }}</template>
            </el-table-column>
            <el-table-column label="状态" width="90" align="center">
              <template #default="{ row }">
                <el-tag size="small" :type="row.status ? 'success' : 'info'" effect="plain">
                  {{ row.status ? '启用' : '停用' }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="last_login_at" label="最近登录" width="170">
              <template #default="{ row }"><span class="muted" style="font-size:12.5px">{{ row.last_login_at || '-' }}</span></template>
            </el-table-column>
            <el-table-column label="操作" width="90" align="center">
              <template #default="{ row }">
                <el-button link type="primary" size="small" @click="openUser(row)">编辑</el-button>
              </template>
            </el-table-column>
          </el-table>
        </el-tab-pane>

        <el-tab-pane label="角色与权限" name="role">
          <el-table :data="roles" stripe size="small" style="margin-bottom:16px">
            <el-table-column prop="role_code" label="角色编码" width="150" />
            <el-table-column prop="role_name" label="角色名称" width="150" />
            <el-table-column label="数据范围" width="120">
              <template #default="{ row }">
                <el-tag size="small" effect="plain">{{ row.data_scope === 'ALL' ? '全部单位' : '本单位' }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="remark" label="职责说明" min-width="280" />
          </el-table>
          <div class="perm-grid">
            <div v-for="p in permissions" :key="p.role" class="perm-card">
              <div class="perm-head">
                <span class="perm-role">{{ p.role }}</span>
                <el-tag size="small" effect="plain" :type="p.scope === '全部单位' ? 'primary' : 'warning'">{{ p.scope }}</el-tag>
              </div>
              <ul class="perm-list">
                <li v-for="item in p.items" :key="item">
                  <el-icon color="#12b3a6"><Check /></el-icon>
                  <span>{{ item }}</span>
                </li>
              </ul>
            </div>
          </div>
        </el-tab-pane>
      </el-tabs>
    </div>

    <el-dialog v-model="userVisible" :title="userForm.id ? '编辑用户' : '新增用户'" width="480px">
      <el-form :model="userForm" label-width="90px">
        <el-form-item label="登录账号" required>
          <el-input v-model="userForm.username" :disabled="!!userForm.id" placeholder="如 bf02" />
        </el-form-item>
        <el-form-item label="姓名" required>
          <el-input v-model="userForm.real_name" />
        </el-form-item>
        <el-form-item label="角色" required>
          <el-select v-model="userForm.role_code" style="width:100%">
            <el-option v-for="r in roles" :key="r.role_code" :label="r.role_name" :value="r.role_code" />
          </el-select>
        </el-form-item>
        <el-form-item v-if="userForm.role_code === 'BRANCH_USER'" label="所属单位" required>
          <el-select v-model="userForm.branch_id" style="width:100%">
            <el-option v-for="b in branches" :key="b.id" :label="b.branch_name" :value="b.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="状态">
          <el-switch v-model="userForm.status" :active-value="1" :inactive-value="0" active-text="启用" inactive-text="停用" />
        </el-form-item>
        <el-alert type="info" :closable="false" show-icon title="新增账号使用系统配置的初始密码（见 README 环境变量说明），密码以 BCrypt 摘要存储" />
      </el-form>
      <template #footer>
        <el-button @click="userVisible = false">取消</el-button>
        <el-button type="primary" @click="saveUserForm">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { Plus, Check } from '@element-plus/icons-vue'
import { listBranches, listRoles, listUsers, saveUser, ROLE_LABEL } from '../api'

const tab = ref('user')
const users = ref([])
const roles = ref([])
const branches = computed(() => listBranches())

async function load() {
  try {
    const [userList, roleList] = await Promise.all([listUsers(), listRoles()])
    users.value = userList
    roles.value = roleList
  } catch (e) {
    ElMessage.error(e.message || '用户数据加载失败')
  }
}
load()

function roleName(code) {
  return ROLE_LABEL[code] || code
}
function roleTag(code) {
  return code === 'SYS_ADMIN' ? 'danger' : code === 'CITY_ADMIN' ? 'primary' : 'warning'
}
function branchOf(id) {
  return id ? branches.value.find((b) => b.id === id)?.branch_name || '-' : '—'
}

const permissions = [
  {
    role: '系统管理员',
    scope: '全部单位',
    items: ['规则配置与版本管理', '基础数据维护', '用户与权限维护', '全部数据查询', '操作日志审计']
  },
  {
    role: '市公司管理员',
    scope: '全部单位',
    items: ['统一录入/导入完成值', '目标数据查询', '触发重新测算', '计提结果导出', '导入批次追溯']
  },
  {
    role: '分公司用户',
    scope: '本单位',
    items: ['本单位目标录入', '目标 Excel 拖入导入', '本单位计提结果查询', '越权访问自动拦截']
  }
]

const userVisible = ref(false)
const userForm = reactive({ id: null, username: '', real_name: '', role_code: 'BRANCH_USER', branch_id: null, status: 1 })

function openUser(row) {
  Object.assign(
    userForm,
    row
      ? { id: row.id, username: row.username, real_name: row.real_name, role_code: row.role_code, branch_id: row.branch_id, status: row.status }
      : { id: null, username: '', real_name: '', role_code: 'BRANCH_USER', branch_id: branches.value[0]?.id, status: 1 }
  )
  userVisible.value = true
}

async function saveUserForm() {
  if (!userForm.username || !userForm.real_name) {
    ElMessage.warning('请填写账号与姓名')
    return
  }
  if (userForm.role_code === 'BRANCH_USER' && !userForm.branch_id) {
    ElMessage.warning('分公司用户必须指定所属单位')
    return
  }
  try {
    await saveUser({ ...userForm, branch_id: userForm.role_code === 'BRANCH_USER' ? userForm.branch_id : null })
    ElMessage.success('已保存')
    userVisible.value = false
    load()
  } catch (e) {
    ElMessage.error(e.message || '保存失败')
  }
}
</script>

<style scoped>
.perm-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(240px, 1fr));
  gap: 14px;
  margin-bottom: 18px;
}

.perm-card {
  border: 1px solid var(--line);
  border-radius: 10px;
  padding: 14px 16px;
  background: #fbfdff;
}

.perm-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 10px;
}

.perm-role { font-weight: 700; }

.perm-list {
  margin: 0;
  padding: 0;
  list-style: none;
  display: grid;
  gap: 7px;
}

.perm-list li {
  display: flex;
  align-items: center;
  gap: 7px;
  font-size: 12.5px;
  color: #475569;
}
</style>
