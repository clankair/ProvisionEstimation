<template>
  <div class="page">
    <el-result icon="warning" title="403 越权访问已被拦截" sub-title="当前账号角色没有该功能的数据权限，如确需使用请联系系统管理员调整角色。">
      <template #extra>
        <el-button type="primary" @click="$router.push('/dashboard')">返回工作台</el-button>
        <el-button @click="$router.push('/login')">切换账号</el-button>
      </template>
    </el-result>
    <div class="card" style="max-width:640px;margin:0 auto">
      <div class="card-body">
        <p class="muted" style="margin:0 0 10px">权限矩阵说明：</p>
        <el-table :data="matrix" size="small" border>
          <el-table-column prop="role" label="角色" width="140" />
          <el-table-column prop="scope" label="数据范围" width="120" />
          <el-table-column prop="perm" label="可用功能" />
        </el-table>
      </div>
    </div>
  </div>
</template>

<script setup>
const matrix = [
  { role: '系统管理员', scope: '全部单位', perm: '规则配置、基础数据、用户与权限、操作日志、全部查询' },
  { role: '市公司管理员', scope: '全部单位', perm: '完成值录入/导入、目标查询、计提测算与结果导出' },
  { role: '分公司用户', scope: '本单位', perm: '本单位目标录入/拖入导入、本单位计提结果查询' }
]
</script>
