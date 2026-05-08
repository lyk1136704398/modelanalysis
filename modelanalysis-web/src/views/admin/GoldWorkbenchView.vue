<template>
  <div class="workbench-page">
    <!-- ========== 顶栏：进度 + 操作 ========== -->
    <div class="top-bar">
      <div class="progress-block">
        <div class="progress-label">
          <span class="progress-title">📋 金标归档进度</span>
          <span class="progress-num">
            <b>{{ goldStats?.byStatus?.parsed ?? 0 }}</b>
            <span class="text-muted"> / {{ goldStats?.total ?? 0 }}</span>
            <b :class="progressClass" style="margin-left:6px">（{{ progressPct }}%）</b>
          </span>
          <el-tag v-if="remaining > 0" type="warning" size="small" style="margin-left:8px">
            待归档 {{ remaining }} 条
          </el-tag>
          <el-tag v-else type="success" size="small" style="margin-left:8px">🎉 全部归档</el-tag>
        </div>
        <el-tooltip
          :content="`failed ${goldStats?.byStatus?.failed ?? 0} · mismatch ${goldStats?.byStatus?.mismatch ?? 0} · pending ${goldStats?.byStatus?.pending ?? 0} · parsed ${goldStats?.byStatus?.parsed ?? 0}`"
          placement="bottom"
        >
          <el-progress
            :percentage="progressPct"
            :stroke-width="10"
            :status="progressPct >= 100 ? 'success' : progressPct >= 80 ? undefined : 'warning'"
            style="flex:1; min-width:200px"
          />
        </el-tooltip>
      </div>

      <div class="top-actions">
        <el-button :icon="IconRefresh" @click="reloadAll">刷新</el-button>
        <el-button :icon="IconUpload" type="success" plain @click="openUpload">
          📥 上传金标
        </el-button>
        <el-button
          type="primary"
          :icon="IconMagicStick"
          :loading="inductionRunning"
          @click="runInduction"
        >
          🤖 W3 一键自动建模
        </el-button>
        <el-button
          type="warning"
          plain
          :loading="batchParseRunning"
          @click="runBatchParse"
        >
          ⚡ 跑批解析（使用已启用模板）
        </el-button>
      </div>
    </div>

    <!-- ========== 主体：左栏 + 右侧 Tab ========== -->
    <el-row :gutter="12" class="main-body">
      <!-- 左栏：系列看板（仅显示有未归档记录的系列） -->
      <el-col :xs="24" :md="7" :lg="6">
        <el-card shadow="never" class="series-card">
          <template #header>
            <div class="flex-row">
              <span class="flex-grow">📚 系列进度</span>
              <el-input
                v-model="seriesFilter"
                size="small"
                placeholder="过滤"
                clearable
                style="width: 100px"
              />
              <el-switch
                v-model="showOnlyIncomplete"
                size="small"
                active-text="仅待归档"
                style="margin-left:6px"
              />
            </div>
          </template>
          <el-table
            :data="filteredSeriesStats"
            v-loading="goldStatsLoading"
            size="small"
            border
            highlight-current-row
            @row-click="onSeriesClick"
            max-height="70vh"
          >
            <el-table-column prop="series_label" label="系列" min-width="100" class-name="mono" />
            <el-table-column label="进度" width="110">
              <template #default="{ row }">
                <el-progress
                  :percentage="seriesCov(row)"
                  :stroke-width="6"
                  :status="seriesCovStatus(row)"
                  :show-text="false"
                />
                <span class="cov-text">{{ row.parsed }}/{{ row.total }}</span>
              </template>
            </el-table-column>
            <el-table-column label="状态" width="100">
              <template #default="{ row }">
                <el-tag v-if="row.failed" type="danger" size="small">✗{{ row.failed }}</el-tag>
                <el-tag v-if="row.mismatch" type="warning" size="small">≠{{ row.mismatch }}</el-tag>
                <el-tag v-if="row.pending" type="info" size="small">⏳{{ row.pending }}</el-tag>
              </template>
            </el-table-column>
          </el-table>
        </el-card>
      </el-col>

      <!-- 右侧：Tab 切换 -->
      <el-col :xs="24" :md="17" :lg="18">
        <el-card shadow="never">
          <el-tabs v-model="activeMainTab" @tab-change="onTabChange">
            <!-- ====== Tab1: 待归档金标 ====== -->
            <el-tab-pane name="gold">
              <template #label>
                <span>
                  📋 待归档金标
                  <el-badge
                    v-if="remaining > 0"
                    :value="remaining"
                    :max="999"
                    type="danger"
                    style="margin-left:4px"
                  />
                </span>
              </template>

              <div class="toolbar">
                <el-input
                  v-model="goldQuery.keyword"
                  placeholder="按型号 / 系列搜索"
                  clearable
                  style="width: 220px"
                  @keyup.enter="reloadGold"
                  @clear="reloadGold"
                />
                <el-select v-model="goldFilter.status" placeholder="状态" clearable style="width: 130px" @change="reloadGold">
                  <el-option label="解析失败" value="failed" />
                  <el-option label="不一致" value="mismatch" />
                  <el-option label="待解析" value="pending" />
                  <el-option label="全部命中" value="parsed" />
                </el-select>
                <el-tag
                  v-if="goldFilter.series"
                  closable
                  type="success"
                  size="small"
                  @close="clearSeriesFilter"
                >
                  {{ goldFilter.series }}
                </el-tag>
                <el-button
                  v-if="goldSelection.length > 0"
                  type="danger"
                  plain
                  size="small"
                  :loading="goldBatchDeleting"
                  @click="onBatchDeleteGold"
                >
                  🗑 删除选中 ({{ goldSelection.length }})
                </el-button>
                <el-button
                  v-if="goldTotal > 0 && (goldFilter.series || goldFilter.status || goldQuery.keyword)"
                  type="danger"
                  size="small"
                  :loading="goldFilterDeleting"
                  @click="onDeleteByFilter"
                >
                  ⚠️ 清空全部 {{ goldTotal }} 条
                </el-button>
              </div>

              <el-table
                ref="goldTableRef"
                :data="goldRows"
                v-loading="goldLoading"
                border
                stripe
                size="small"
                highlight-current-row
                @selection-change="onGoldSelectionChange"
              >
                <el-table-column type="selection" width="40" />
                <el-table-column prop="modelCode" label="型号" min-width="180" class-name="mono" show-overflow-tooltip />
                <el-table-column prop="seriesLabel" label="系列" width="100" class-name="mono" />
                <el-table-column prop="brandHint" label="品牌" width="80" class-name="mono" />
                <el-table-column label="状态" width="90">
                  <template #default="{ row }">
                    <el-tag :type="goldStatusType(row.parseStatus)" size="small">
                      {{ goldStatusText(row.parseStatus) }}
                    </el-tag>
                  </template>
                </el-table-column>
                <el-table-column prop="parseTemplateCode" label="命中模板" min-width="150" class-name="mono" show-overflow-tooltip />
                <el-table-column label="操作" width="200" fixed="right">
                  <template #default="{ row }">
                    <el-button size="small" type="primary" link @click.stop="openCreateTemplate(row)">
                      ✏️ 新建模板
                    </el-button>
                    <el-button size="small" type="success" link @click.stop="openDetail(row)">
                      详情
                    </el-button>
                    <el-button size="small" link @click.stop="parseOne(row)">
                      解析
                    </el-button>
                  </template>
                </el-table-column>
              </el-table>

              <div class="pager">
                <el-pagination
                  v-model:current-page="goldQuery.page"
                  v-model:page-size="goldQuery.size"
                  :total="goldTotal"
                  :page-sizes="[20, 50, 100]"
                  background
                  layout="total, sizes, prev, pager, next"
                  @current-change="reloadGold"
                  @size-change="reloadGold"
                />
              </div>
            </el-tab-pane>

            <!-- ====== Tab2: 草稿模板审核 ====== -->
            <el-tab-pane name="draft">
              <template #label>
                <span>
                  🗂 草稿模板审核
                  <el-badge
                    v-if="draftCount > 0"
                    :value="draftCount"
                    :max="99"
                    type="warning"
                    style="margin-left:4px"
                  />
                </span>
              </template>

              <div class="toolbar">
                <el-input
                  v-model="draftQuery.keyword"
                  placeholder="模板编码 / 签名"
                  clearable
                  style="width: 220px"
                  @keyup.enter="reloadDraft"
                  @clear="reloadDraft"
                />
                <el-button :icon="IconRefresh" @click="reloadDraft">刷新</el-button>
                <el-button type="primary" :icon="IconPlus" @click="openCreateTemplate(null)">
                  新建模板
                </el-button>
                <el-button
                  v-if="draftSelection.length > 0"
                  type="danger"
                  plain
                  size="small"
                  :loading="draftBatchDeleting"
                  @click="onBatchDeleteDraft"
                >
                  🗑 删除选中 ({{ draftSelection.length }})
                </el-button>
                <div v-if="tplStats" class="stats-inline">
                  <el-tag type="warning" size="small" effect="plain">
                    草稿 {{ draftCount }} 个
                  </el-tag>
                  <el-tag type="success" size="small" effect="plain">
                    真实覆盖 {{ tplStats.realParsed }}/{{ tplStats.totalGold }}
                    （{{ realCovPct }}%）
                  </el-tag>
                </div>
              </div>

              <el-table
                ref="draftTableRef"
                :data="draftRows"
                v-loading="draftLoading"
                border
                stripe
                size="small"
                @selection-change="onDraftSelectionChange"
              >
                <el-table-column type="selection" width="40" />
                <el-table-column label="模板编码" min-width="200" class-name="mono">
                  <template #default="{ row }">
                    <el-button link type="primary" @click.stop="openReview(row)">
                      {{ row.templateCode }}
                    </el-button>
                  </template>
                </el-table-column>
                <el-table-column prop="brandCode" label="品牌" width="90" class-name="mono" />
                <el-table-column prop="seriesCode" label="系列" width="100" class-name="mono" />
                <el-table-column label="来源" width="90">
                  <template #default="{ row }">
                    <el-tag :type="sourceColor(row.source)" size="small" effect="plain">
                      {{ sourceText(row.source) }}
                    </el-tag>
                  </template>
                </el-table-column>
                <el-table-column label="状态" width="90">
                  <template #default="{ row }">
                    <el-tag :type="tplStatusColor(row.status)" size="small">
                      {{ tplStatusText(row.status) }}
                    </el-tag>
                  </template>
                </el-table-column>
                <el-table-column prop="support" label="样本数" width="80" align="center" />
                <el-table-column prop="confidence" label="置信度" width="80" align="center" />
                <el-table-column label="操作" width="200" fixed="right">
                  <template #default="{ row }">
                    <el-button size="small" type="success" link @click.stop="onQuickActivate(row)">
                      🚀 激活
                    </el-button>
                    <el-button size="small" link @click.stop="openReview(row)">审核</el-button>
                    <el-button size="small" type="danger" link @click.stop="onDeleteDraft(row)">删除</el-button>
                  </template>
                </el-table-column>
              </el-table>

              <div class="pager">
                <el-pagination
                  v-model:current-page="draftQuery.page"
                  v-model:page-size="draftQuery.size"
                  :total="draftTotal"
                  :page-sizes="[20, 50, 100]"
                  background
                  layout="total, sizes, prev, pager, next"
                  @current-change="reloadDraft"
                  @size-change="reloadDraft"
                />
              </div>
            </el-tab-pane>
          </el-tabs>
        </el-card>
      </el-col>
    </el-row>

    <!-- ========== 金标详情对话框 ========== -->
    <el-dialog v-model="detailVisible" :title="`第 ${currentGold?.rowNo} 行·解析详情`" width="760px" top="6vh">
      <div v-if="currentGold">
        <el-descriptions :column="2" border size="small">
          <el-descriptions-item label="型号" :span="2">
            <span class="mono">{{ currentGold.modelCode }}</span>
          </el-descriptions-item>
          <el-descriptions-item label="物料名称">{{ currentGold.materialName }}</el-descriptions-item>
          <el-descriptions-item label="品牌推断">{{ currentGold.brandHint || '-' }}</el-descriptions-item>
          <el-descriptions-item label="状态">
            <el-tag :type="goldStatusType(currentGold.parseStatus)" size="small">
              {{ goldStatusText(currentGold.parseStatus) }}
            </el-tag>
          </el-descriptions-item>
          <el-descriptions-item label="命中模板">{{ currentGold.parseTemplateCode || '-' }}</el-descriptions-item>
        </el-descriptions>
        <el-tabs v-model="detailTab" style="margin-top:12px">
          <el-tab-pane label="字段对账" name="diff">
            <el-table :data="diffRows" border size="small">
              <el-table-column prop="slot" label="段位" width="140" class-name="mono" />
              <el-table-column prop="gold" label="金标值" min-width="120" class-name="mono" />
              <el-table-column prop="parsed" label="解析值" min-width="120" class-name="mono" />
              <el-table-column label="结果" width="100">
                <template #default="{ row }">
                  <el-tag :type="diffTagType(row.kind)" size="small">{{ diffKindText(row.kind) }}</el-tag>
                </template>
              </el-table-column>
            </el-table>
          </el-tab-pane>
          <el-tab-pane label="金标 JSON" name="gold">
            <pre class="json-block">{{ formatJson(currentGold.goldSlotsJson) }}</pre>
          </el-tab-pane>
          <el-tab-pane label="解析结果 JSON" name="result">
            <pre class="json-block">{{ formatJson(currentGold.parseResultJson) }}</pre>
          </el-tab-pane>
        </el-tabs>
      </div>
      <template #footer>
        <el-button @click="detailVisible = false">关闭</el-button>
        <el-button type="warning" @click="openCreateTemplate(currentGold!)">✏️ 新建模板</el-button>
        <el-button type="primary" :loading="parseRowLoading" @click="parseCurrent">重跑解析</el-button>
      </template>
    </el-dialog>

    <!-- ========== 上传金标对话框 ========== -->
    <el-dialog v-model="uploadVisible" title="📥 批量上传金标 (Excel)" width="720px" top="6vh" :close-on-click-modal="false">
      <div class="upload-header-actions">
        <el-button
          type="success"
          plain
          size="small"
          :loading="templateDownloading"
          @click="onDownloadTemplate"
        >
          ⬇️ 下载填写模板
        </el-button>
        <span class="text-muted" style="font-size:12px">
          下载 Excel 模板，填入数据后再上传
        </span>
      </div>
      <el-divider style="margin: 8px 0" />
      <el-upload
        drag
        :auto-upload="false"
        :show-file-list="true"
        :limit="1"
        accept=".xlsx,.xls"
        :on-change="onPickFile"
        :on-remove="() => (uploadFile = null)"
        :file-list="uploadFileList"
      >
        <el-icon class="el-icon--upload"><IconUploadFilled /></el-icon>
        <div class="el-upload__text">将 <b>Excel (.xlsx)</b> 文件拖到此处，或<em>点击选择</em></div>
        <template #tip>
          <div class="text-muted upload-tip">
            · 第一行为<b>列头</b>，必填列 <code>model_code</code>（或中文「型号」）<br />
            · 可选列 <code>material_name / brand_hint / series_label / gold_slots_json</code> 等<br />
            · 重复 <code>model_code</code> 自动跳过
          </div>
        </template>
      </el-upload>

      <div v-if="uploadReport" class="upload-report" :class="{ 'has-failed': uploadReport.failed > 0 }">
        <el-descriptions :column="4" border size="small">
          <el-descriptions-item label="总行">{{ uploadReport.total }}</el-descriptions-item>
          <el-descriptions-item label="新入库">
            <span style="color:#67c23a;font-weight:600">{{ uploadReport.imported }}</span>
          </el-descriptions-item>
          <el-descriptions-item label="重复跳过">{{ uploadReport.skipped }}</el-descriptions-item>
          <el-descriptions-item label="校验失败">
            <span :style="{ color: uploadReport.failed ? '#f56c6c' : '#909399' }">{{ uploadReport.failed }}</span>
          </el-descriptions-item>
        </el-descriptions>
        <el-collapse v-if="uploadReport.errors?.length" style="margin-top:8px">
          <el-collapse-item :title="`错误明细 (${uploadReport.errors.length})`" name="err">
            <ul class="error-list">
              <li v-for="(e, i) in uploadReport.errors.slice(0, 50)" :key="i">
                <span class="mono">行 {{ e.row }}</span> - {{ e.msg }}
              </li>
            </ul>
          </el-collapse-item>
        </el-collapse>
      </div>

      <template #footer>
        <el-button @click="uploadVisible = false">关闭</el-button>
        <el-button :loading="uploading" type="primary" @click="onUploadSubmit">
          {{ uploadReport ? '重新上传' : '上传' }}
        </el-button>
      </template>
    </el-dialog>

    <!-- ========== 新建/编辑模板对话框 ========== -->
    <el-dialog
      v-model="tplDialogVisible"
      :title="editing.id ? `✏️ 编辑模板 · ${editing.templateCode}` : '✏️ 新建模板'"
      width="820px"
      top="4vh"
      :close-on-click-modal="false"
    >
      <el-tabs v-model="tplActiveTab">
        <el-tab-pane label="基本信息" name="meta">
          <el-form label-width="100px" size="small">
            <el-row :gutter="12">
              <el-col :span="12">
                <el-form-item label="模板编码" required>
                  <el-input v-model="editing.templateCode" :disabled="!!editing.id" placeholder="例：abb_SJ200_basic" />
                </el-form-item>
              </el-col>
              <el-col :span="12">
                <el-form-item label="签名串">
                  <el-input v-model="editing.templateSignature" class="mono" placeholder="可选" />
                </el-form-item>
              </el-col>
            </el-row>
            <el-row :gutter="12">
              <el-col :span="8">
                <el-form-item label="品牌" required>
                  <el-select v-model="editing.brandCode" filterable placeholder="选择品牌">
                    <el-option
                      v-for="b in brands"
                      :key="b.brandCode"
                      :label="`${b.brandNameCn || b.brandCode}　(${b.brandCode})`"
                      :value="b.brandCode"
                    />
                  </el-select>
                </el-form-item>
              </el-col>
              <el-col :span="8">
                <el-form-item label="系列" required>
                  <el-input v-model="editing.seriesCode" placeholder="例：SJ200" />
                </el-form-item>
              </el-col>
              <el-col :span="8">
                <el-form-item label="设备类型" required>
                  <el-select v-model="editing.deviceTypeCode" filterable placeholder="选择类型">
                    <el-option
                      v-for="d in deviceTypes"
                      :key="d.typeCode"
                      :label="`${d.typeNameCn || d.typeCode}　(${d.typeCode})`"
                      :value="d.typeCode"
                    />
                  </el-select>
                </el-form-item>
              </el-col>
            </el-row>
            <el-row :gutter="12">
              <el-col :span="8">
                <el-form-item label="状态">
                  <el-select v-model="editing.status">
                    <el-option label="草稿" value="draft" />
                    <el-option label="待审核" value="pending_review" />
                    <el-option label="已启用" value="active" />
                  </el-select>
                </el-form-item>
              </el-col>
              <el-col :span="8">
                <el-form-item label="样本数">
                  <el-input-number v-model="editing.support" :min="0" />
                </el-form-item>
              </el-col>
              <el-col :span="8">
                <el-form-item label="灰度比例">
                  <el-input-number v-model="editing.grayRatio" :step="0.1" :min="0" :max="1" :precision="3" />
                </el-form-item>
              </el-col>
            </el-row>
            <el-form-item label="备注">
              <el-input v-model="editing.remark" type="textarea" :rows="2" />
            </el-form-item>
          </el-form>
        </el-tab-pane>

        <el-tab-pane label="结构与正则" name="struct">
          <div class="struct-toolbar">
            <el-button
              type="success"
              size="small"
              :loading="llmAssisting"
              :disabled="!editing.seriesCode"
              @click="onLlmAssist"
            >
              🧠 LLM 辅助生成结构
            </el-button>
            <span class="text-muted" style="font-size:12px">
              （需先填好品牌/系列和样本输入，将用 LLM 推断正则结构）
            </span>
          </div>
          <el-form label-width="100px" size="small">
            <el-form-item label="结构定义">
              <el-input
                v-model="editing.templateStruct"
                type="textarea"
                :rows="14"
                class="mono"
                :placeholder="structPlaceholder"
              />
            </el-form-item>
            <el-form-item label="必填段位">
              <el-input
                v-model="editing.requiredSlots"
                type="textarea"
                :rows="2"
                class="mono"
                placeholder='例：["breaking","trip_curve","current","pole"]'
              />
            </el-form-item>
            <el-form-item label="样例输入">
              <el-input
                v-model="editing.exampleInputs"
                type="textarea"
                :rows="3"
                class="mono"
                placeholder='例：["iC65N C16 1P","iC65H D32 3P"]'
              />
            </el-form-item>
          </el-form>
        </el-tab-pane>

        <el-tab-pane label="正则试算" name="test">
          <el-form label-width="100px" size="small">
            <el-form-item label="正则表达式">
              <el-input v-model="testReq.regex" type="textarea" :rows="3" class="mono" />
            </el-form-item>
            <el-form-item label="样例输入">
              <el-input v-model="testReq.sample" class="mono" />
            </el-form-item>
            <el-form-item label="去空白">
              <el-switch v-model="testReq.compactWhitespace" />
              <span class="text-muted" style="margin-left:8px;font-size:12px">与 L3 保持一致，建议打开</span>
            </el-form-item>
            <el-form-item>
              <el-button type="primary" :loading="testLoading" @click="onRegexTest">试算</el-button>
              <el-button @click="copyToStruct">填回结构</el-button>
            </el-form-item>
            <el-form-item v-if="testResult" label="结果">
              <div class="test-result">
                <el-tag :type="testResult.matched ? 'success' : 'danger'">
                  {{ testResult.matched ? '✅ 全部命中' : '❌ 未命中' }}
                </el-tag>
                <div v-if="testResult.error" class="text-muted" style="margin-top:4px">{{ testResult.error }}</div>
                <div class="mono" style="font-size:12px;margin-top:4px">去空白后 = "{{ testResult.compact }}"</div>
                <el-table v-if="testResult.matched && testResult.groups?.length" :data="testResult.groups" border size="small" style="margin-top:8px">
                  <el-table-column prop="name" label="命名组" width="160" class-name="mono" />
                  <el-table-column prop="value" label="抽取值" min-width="180" class-name="mono" />
                </el-table>
              </div>
            </el-form-item>
          </el-form>
        </el-tab-pane>
      </el-tabs>

      <template #footer>
        <el-button @click="tplDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="tplSaving" @click="onSaveTemplate">保存</el-button>
      </template>
    </el-dialog>

    <!-- ========== 模板审核抽屉 ========== -->
    <el-drawer
      v-model="reviewVisible"
      :title="reviewData?.template?.templateCode ? `🔍 审核 · ${reviewData.template.templateCode}` : '🔍 模板审核'"
      direction="rtl"
      size="60%"
    >
      <div v-loading="reviewLoading" class="review-body">
        <template v-if="reviewData">
          <el-descriptions :column="3" border size="small" class="review-meta">
            <el-descriptions-item label="品牌"><span class="mono">{{ reviewData.template.brandCode }}</span></el-descriptions-item>
            <el-descriptions-item label="系列"><span class="mono">{{ reviewData.template.seriesCode }}</span></el-descriptions-item>
            <el-descriptions-item label="来源">
              <el-tag :type="sourceColor(reviewData.template.source ?? '')" size="small" effect="plain">
                {{ sourceText(reviewData.template.source ?? '') }}
              </el-tag>
            </el-descriptions-item>
            <el-descriptions-item label="状态">
              <el-tag :type="tplStatusColor(reviewData.template.status ?? '')" size="small">
                {{ tplStatusText(reviewData.template.status ?? '') }}
              </el-tag>
            </el-descriptions-item>
            <el-descriptions-item label="样本数"><span class="mono">{{ reviewData.template.support ?? '-' }}</span></el-descriptions-item>
            <el-descriptions-item label="confidence"><span class="mono">{{ reviewData.template.confidence ?? '-' }}</span></el-descriptions-item>
            <el-descriptions-item label="正则" :span="3">
              <code class="regex-block">{{ reviewRegex }}</code>
            </el-descriptions-item>
          </el-descriptions>

          <div class="review-summary">
            <el-tag type="success" size="default">✓ 命中 {{ reviewData.matchedCount ?? 0 }} / {{ reviewData.sampleCount ?? 0 }}</el-tag>
            <el-tag v-if="reviewMissCount > 0" type="danger" size="default">✗ 未命中 {{ reviewMissCount }}</el-tag>
            <el-tag v-if="reviewDiffSum > 0" type="warning" size="default">≠ 字段不一致 {{ reviewDiffSum }}</el-tag>
            <span v-if="reviewSampleEmpty" class="text-muted">（无关联簇 · 可只看正则）</span>
          </div>

          <el-table
            v-if="!reviewSampleEmpty"
            :data="reviewData.samples"
            border
            stripe
            size="small"
            class="review-table"
          >
            <el-table-column label="型号" min-width="200" class-name="mono">
              <template #default="{ row }">
                <div>{{ row.modelCode }}</div>
                <div v-if="row.normalized && row.normalized !== row.modelCode" class="normalized-line">→ {{ row.normalized }}</div>
              </template>
            </el-table-column>
            <el-table-column label="匹配" width="90" align="center">
              <template #default="{ row }">
                <el-tag v-if="row.matched" type="success" size="small">✓</el-tag>
                <el-tag v-else type="danger" size="small">✗</el-tag>
              </template>
            </el-table-column>
            <el-table-column label="抽取字段 / 金标对比" min-width="280">
              <template #default="{ row }">
                <div v-if="!row.matched" class="text-muted">-</div>
                <div v-else>
                  <div
                    v-for="[k, v] in fieldEntries(row)"
                    :key="k"
                    class="kv-line"
                    :class="{ diff: row.diff && row.diff[k] }"
                  >
                    <span class="k mono">{{ k }}</span>
                    <span class="v mono">{{ v }}</span>
                    <span v-if="row.diff && row.diff[k]" class="gold mono">⚠ 金标={{ row.diff[k].gold }}</span>
                  </div>
                </div>
              </template>
            </el-table-column>
          </el-table>
        </template>
      </div>
      <template #footer>
        <div class="review-footer">
          <el-button @click="reviewVisible = false">关闭</el-button>
          <el-button
            v-if="reviewData"
            type="warning"
            plain
            @click="openEditFromReview"
          >
            ✏️ 编辑
          </el-button>
          <el-button
            v-if="reviewData?.template?.status !== 'archived'"
            type="info"
            plain
            :loading="reviewActing"
            @click="onReviewStatus('archived')"
          >
            📦 归档（拒绝）
          </el-button>
          <el-button
            v-if="reviewData?.template?.status !== 'active'"
            type="success"
            :loading="reviewActing"
            @click="onReviewStatus('active')"
          >
            🚀 激活
          </el-button>
        </div>
      </template>
    </el-drawer>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, ElNotification } from 'element-plus'
import type { UploadFile, UploadFiles } from 'element-plus'
import {
  Refresh as IconRefresh,
  Upload as IconUpload,
  MagicStick as IconMagicStick,
  UploadFilled as IconUploadFilled,
  Plus as IconPlus
} from '@element-plus/icons-vue'
import { goldApi, type GoldDataset, type GoldImportReport, type GoldStats } from '@/api/admin/gold'
import { inductionApi } from '@/api/admin/induction'
import {
  templateApi,
  type ModelTemplate,
  type RegexTestResponse,
  type TemplateSamplesResponse,
  type TemplateStats
} from '@/api/admin/template'
import { brandApi, type DictBrand } from '@/api/admin/brand'
import { deviceTypeApi, type DictDeviceType } from '@/api/admin/deviceType'

// ========================= 金标统计与系列 =========================
const goldStats = ref<GoldStats | null>(null)
const goldStatsLoading = ref(false)
const seriesFilter = ref('')
const showOnlyIncomplete = ref(true)

const progressPct = computed(() => {
  const tot = goldStats.value?.total ?? 0
  if (!tot) return 0
  return Math.round(((goldStats.value?.byStatus?.parsed ?? 0) / tot) * 1000) / 10
})
const progressClass = computed(() => {
  if (progressPct.value >= 95) return 'text-success'
  if (progressPct.value >= 70) return 'text-warning'
  return 'text-danger'
})
const remaining = computed(() => {
  const s = goldStats.value?.byStatus || {}
  return (s.failed ?? 0) + (s.mismatch ?? 0) + (s.pending ?? 0)
})
const filteredSeriesStats = computed(() => {
  const all = goldStats.value?.bySeries || []
  let list = showOnlyIncomplete.value
    ? all.filter((r) => (r.failed ?? 0) + (r.mismatch ?? 0) + (r.pending ?? 0) > 0)
    : all
  if (seriesFilter.value) {
    const k = seriesFilter.value.toLowerCase()
    list = list.filter((r) => (r.series_label || '').toLowerCase().includes(k))
  }
  return list
})

function seriesCov(row: { parsed: number; total: number }) {
  if (!row.total) return 0
  return Math.round((row.parsed / row.total) * 100)
}
function seriesCovStatus(row: { parsed: number; total: number }) {
  const c = seriesCov(row)
  if (c >= 80) return 'success'
  if (c >= 40) return 'warning'
  return 'exception'
}

async function loadGoldStats() {
  goldStatsLoading.value = true
  try {
    const r = await goldApi.stats()
    goldStats.value = r.data!
  } finally {
    goldStatsLoading.value = false
  }
}

// ========================= 金标明细列表 =========================
const goldRows = ref<GoldDataset[]>([])
const goldTotal = ref(0)
const goldLoading = ref(false)
const goldFilter = reactive({ series: '', status: 'failed' })
const goldQuery = reactive({ page: 1, size: 50, keyword: '' })

function goldStatusType(s?: string) {
  return ({ parsed: 'success', mismatch: 'warning', partial: 'warning', failed: 'danger', pending: 'info' } as Record<string, string>)[s || ''] || 'info'
}
function goldStatusText(s?: string): string {
  return ({ pending: '待解析', parsed: '全部命中', partial: '部分命中', mismatch: '不一致', failed: '解析失败' } as Record<string, string>)[s || ''] || (s || '-')
}

async function reloadGold() {
  goldLoading.value = true
  try {
    const r = await goldApi.page({ page: goldQuery.page, size: goldQuery.size, keyword: goldQuery.keyword, series: goldFilter.series, status: goldFilter.status })
    goldRows.value = r.data!.records
    goldTotal.value = r.data!.total
  } finally {
    goldLoading.value = false
  }
}

function onSeriesClick(row: { series_label: string }) {
  goldFilter.series = goldFilter.series === row.series_label ? '' : row.series_label
  goldQuery.page = 1
  reloadGold()
}
function clearSeriesFilter() {
  goldFilter.series = ''
  goldQuery.page = 1
  reloadGold()
}
async function parseOne(row: GoldDataset) {
  if (!row.id) return
  await goldApi.parseOne(row.id)
  ElMessage.success(`#${row.rowNo} 已解析`)
  reloadAll()
}

// ========================= 金标详情 =========================
const detailVisible = ref(false)
const detailTab = ref('diff')
const currentGold = ref<GoldDataset | null>(null)
const parseRowLoading = ref(false)

const diffRows = computed(() => {
  if (!currentGold.value?.parseDiffJson) return []
  let obj: Record<string, unknown>
  try { obj = JSON.parse(currentGold.value.parseDiffJson) } catch { return [] }
  const out: Array<{ slot: string; gold?: string; parsed?: string; kind: string }> = []
  const push = (kind: string, arr: unknown) => {
    if (!Array.isArray(arr)) return
    for (const r of arr as Array<Record<string, unknown>>) {
      out.push({ slot: String(r.slot ?? ''), gold: r.gold == null ? '-' : String(r.gold), parsed: r.parsed == null ? '-' : String(r.parsed), kind })
    }
  }
  push('matched', obj.matched); push('mismatched', obj.mismatched)
  push('missingFromParse', obj.missingFromParse); push('extraFromParse', obj.extraFromParse)
  return out
})
function diffTagType(k: string) {
  return ({ matched: 'success', mismatched: 'danger', missingFromParse: 'warning', extraFromParse: 'info' } as Record<string, string>)[k] || ''
}
function diffKindText(k: string) {
  return ({ matched: '一致', mismatched: '不一致', missingFromParse: '解析缺失', extraFromParse: '解析多出' } as Record<string, string>)[k] || k
}
function formatJson(s?: string) {
  if (!s) return ''
  try { return JSON.stringify(JSON.parse(s), null, 2) } catch { return s }
}
async function openDetail(row: GoldDataset) {
  if (!row.id) return
  const r = await goldApi.get(row.id)
  currentGold.value = r.data!
  detailTab.value = 'diff'
  detailVisible.value = true
}
async function parseCurrent() {
  if (!currentGold.value?.id) return
  parseRowLoading.value = true
  try {
    await goldApi.parseOne(currentGold.value.id)
    const r = await goldApi.get(currentGold.value.id)
    currentGold.value = r.data!
    ElMessage.success('已重新解析')
    loadGoldStats()
  } finally {
    parseRowLoading.value = false
  }
}

// ========================= W3 自动建模 =========================
const inductionRunning = ref(false)

async function runInduction() {
  if (inductionRunning.value) { ElMessage.warning('已有自动建模正在进行，请等待'); return }
  try {
    await ElMessageBox.confirm(
      `将对 ${remaining.value} 条未解析金标跑 W3 聚类建模，产出 draft 模板。完成后请到「草稿模板审核」Tab 审核激活。`,
      '🤖 W3 一键自动建模',
      { confirmButtonText: '开始建模', cancelButtonText: '取消', type: 'info' }
    )
  } catch { return }
  inductionRunning.value = true
  ElMessage.info('正在触发 W3 自动建模…')
  try {
    const r = await inductionApi.run(true, false)
    const d = r.data!
    ElNotification({
      title: `🤖 自动建模完成 (job=${d.jobCode})`,
      type: 'success',
      duration: 0,
      message: `聚类 ${d.clustersFound} 个，候选 ${d.candidatesGenerated} 个，新 draft ${d.candidatesDrafted} 个，跳过 ${d.candidatesSkipped} 个。请到「草稿模板审核」Tab 审核激活。`
    })
    activeMainTab.value = 'draft'
    await reloadAll()
  } catch (ex) {
    ElMessage.error('自动建模失败：' + ((ex as Error).message || ''))
  } finally {
    inductionRunning.value = false
  }
}

// ========================= 跑批解析 =========================
const batchParseRunning = ref(false)

async function runBatchParse() {
  batchParseRunning.value = true
  try {
    await templateApi.reload()
    const [r1, r2, r3] = await Promise.all([
      goldApi.runBatch({ status: 'failed', limit: 500 }),
      goldApi.runBatch({ status: 'mismatch', limit: 500 }),
      goldApi.runBatch({ status: 'pending', limit: 500 })
    ])
    const total = (r1.data?.total ?? 0) + (r2.data?.total ?? 0) + (r3.data?.total ?? 0)
    const parsed = (r1.data?.parsed ?? 0) + (r2.data?.parsed ?? 0) + (r3.data?.parsed ?? 0)
    ElNotification({ title: '⚡ 跑批解析完成', type: 'success', message: `处理 ${total} 条，新解析成功 ${parsed} 条` })
    await reloadAll()
  } catch (ex) {
    ElMessage.error('跑批失败：' + ((ex as Error).message || ''))
  } finally {
    batchParseRunning.value = false
  }
}

// ========================= 上传 =========================
const uploadVisible = ref(false)
const uploadFile = ref<File | null>(null)
const uploadFileList = ref<UploadFiles>([])
const uploadReport = ref<GoldImportReport | null>(null)
const uploading = ref(false)
const templateDownloading = ref(false)

function openUpload() {
  uploadVisible.value = true; uploadFile.value = null; uploadFileList.value = []; uploadReport.value = null
}

async function onDownloadTemplate() {
  templateDownloading.value = true
  try {
    await goldApi.downloadTemplate()
  } catch (ex) {
    ElMessage.error('模板下载失败：' + ((ex as Error).message || ''))
  } finally {
    templateDownloading.value = false
  }
}
function onPickFile(file: UploadFile, files: UploadFiles) {
  uploadFile.value = (file.raw as File) ?? null; uploadFileList.value = files; uploadReport.value = null
}
async function onUploadSubmit() {
  if (!uploadFile.value) { ElMessage.warning('请先选择 Excel 文件'); return }
  const name = uploadFile.value.name.toLowerCase()
  if (!name.endsWith('.xlsx') && !name.endsWith('.xls')) { ElMessage.warning('仅支持 .xlsx / .xls'); return }
  uploading.value = true
  try {
    const r = await goldApi.upload(uploadFile.value)
    const report = r.data
    uploadReport.value = report ?? null
    if (!report) return
    if (report.imported > 0) {
      ElNotification({ title: '📥 上传完成', type: 'success', message: `新入库 ${report.imported} 行；重复跳过 ${report.skipped}；失败 ${report.failed}` })
      await reloadAll()
      try {
        await ElMessageBox.confirm(`已新入库 ${report.imported} 行。是否立即触发 W3 一键自动建模？`, '🤖 立即建模？', { confirmButtonText: '立即建模', cancelButtonText: '稍后', type: 'success' })
        uploadVisible.value = false
        await runInduction()
      } catch { /* 用户取消 */ }
    } else {
      ElMessage.info(`没有新行入库；${report.skipped} 行重复跳过`)
    }
  } catch (ex) {
    ElMessage.error('上传失败：' + ((ex as Error).message || ''))
  } finally {
    uploading.value = false
  }
}

// ========================= 草稿模板列表 =========================
const draftRows = ref<ModelTemplate[]>([])
const draftTotal = ref(0)
const draftLoading = ref(false)
const draftQuery = reactive({ page: 1, size: 20, keyword: '' })
const tplStats = ref<TemplateStats | null>(null)

const draftCount = computed(() => tplStats.value?.byStatus?.draft ?? 0)
const realCovPct = computed(() => {
  if (!tplStats.value?.totalGold) return 0
  return Math.round((tplStats.value.realParsed / tplStats.value.totalGold) * 1000) / 10
})

async function reloadDraft() {
  draftLoading.value = true
  try {
    const r = await templateApi.page({ page: draftQuery.page, size: draftQuery.size, keyword: draftQuery.keyword, status: 'draft' } as Record<string, unknown>)
    draftRows.value = r.data!.records
    draftTotal.value = r.data!.total
  } finally {
    draftLoading.value = false
  }
}
async function loadTplStats() {
  try {
    const r = await templateApi.stats({})
    tplStats.value = r.data ?? null
  } catch { /* ignore */ }
}

function tplStatusColor(s?: string) {
  return ({ active: 'success', pending_review: 'warning', draft: 'info', archived: 'danger' }[s || ''] || 'info') as 'success' | 'warning' | 'info' | 'danger'
}
function tplStatusText(s?: string): string {
  return ({ draft: '草稿', pending_review: '待审核', active: '已启用', archived: '已归档' }[s || ''] || (s || '-'))
}
function sourceColor(s?: string): 'primary' | 'success' | 'warning' | 'info' | 'danger' {
  return ({ manual: 'primary', msa: 'warning', llm: 'success', feedback: 'info' }[s || ''] || 'info') as 'primary' | 'success' | 'warning' | 'info' | 'danger'
}
function sourceText(s?: string): string {
  return ({ manual: '✋ 手工', msa: '🤖 自动', llm: '🧠 大模型', feedback: '📝 反馈' }[s || ''] || (s || '-'))
}

async function onQuickActivate(row: ModelTemplate) {
  if (!row.id) return
  try {
    await ElMessageBox.confirm(`确定激活「${row.templateCode}」？激活后立即生效。`, '🚀 激活确认', { type: 'warning', confirmButtonText: '激活', cancelButtonText: '取消' })
  } catch { return }
  await templateApi.changeStatus(row.id, 'active')
  ElMessage.success(`已激活：${row.templateCode}`)
  await reloadAll()
}
async function onDeleteDraft(row: ModelTemplate) {
  if (!row.id) return
  try { await ElMessageBox.confirm(`确定删除草稿「${row.templateCode}」？`, '删除确认', { type: 'warning' }) } catch { return }
  await templateApi.remove(row.id)
  ElMessage.success('已删除')
  reloadDraft()
}

// ========================= 批量删除：金标 =========================
const goldSelection = ref<GoldDataset[]>([])
const goldBatchDeleting = ref(false)
const goldFilterDeleting = ref(false)
function onGoldSelectionChange(s: GoldDataset[]) { goldSelection.value = s }

async function onDeleteByFilter() {
  const total = goldTotal.value
  if (total === 0) return
  const label = goldFilter.series
    ? `系列「${goldFilter.series}」下的全部 ${total} 条`
    : `当前筛选条件下的全部 ${total} 条`
  try {
    await ElMessageBox.confirm(
      `确定删除${label}金标记录？此操作不可恢复，删除后可重新导入。`,
      '⚠️ 清空确认', { type: 'error', confirmButtonText: '确定删除', cancelButtonText: '取消' }
    )
  } catch { return }
  goldFilterDeleting.value = true
  try {
    const r = await goldApi.deleteByFilter({
      series: goldFilter.series || undefined,
      status: goldFilter.status || undefined,
      keyword: goldQuery.keyword || undefined
    })
    ElMessage.success(`已删除 ${r.data ?? total} 条记录`)
    goldSelection.value = []
    goldFilter.series = ''
    await reloadAll()
  } catch (ex) {
    ElMessage.error('清空失败：' + ((ex as Error).message || ''))
  } finally {
    goldFilterDeleting.value = false
  }
}

async function onBatchDeleteGold() {
  if (goldSelection.value.length === 0) return
  try {
    await ElMessageBox.confirm(
      `确定删除选中的 ${goldSelection.value.length} 条金标记录？此操作不可恢复。`,
      '批量删除确认', { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消' }
    )
  } catch { return }
  goldBatchDeleting.value = true
  try {
    const ids = goldSelection.value.map(r => r.id!).filter(Boolean)
    await goldApi.batchRemove(ids)
    ElMessage.success(`已删除 ${ids.length} 条金标记录`)
    goldSelection.value = []
    await reloadAll()
  } catch (ex) {
    ElMessage.error('批量删除失败：' + ((ex as Error).message || ''))
  } finally {
    goldBatchDeleting.value = false
  }
}

// ========================= 批量删除：草稿模板 =========================
const draftSelection = ref<ModelTemplate[]>([])
const draftBatchDeleting = ref(false)
function onDraftSelectionChange(s: ModelTemplate[]) { draftSelection.value = s }

async function onBatchDeleteDraft() {
  if (draftSelection.value.length === 0) return
  try {
    await ElMessageBox.confirm(
      `确定删除选中的 ${draftSelection.value.length} 个草稿模板？此操作不可恢复。`,
      '批量删除确认', { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消' }
    )
  } catch { return }
  draftBatchDeleting.value = true
  try {
    await Promise.all(draftSelection.value.map(r => templateApi.remove(r.id!)))
    ElMessage.success(`已删除 ${draftSelection.value.length} 个草稿模板`)
    draftSelection.value = []
    await reloadAll()
  } catch (ex) {
    ElMessage.error('批量删除失败：' + ((ex as Error).message || ''))
  } finally {
    draftBatchDeleting.value = false
  }
}

// ========================= 字典数据 =========================
const brands = ref<DictBrand[]>([])
const deviceTypes = ref<DictDeviceType[]>([])

async function loadDicts() {
  const [b, d] = await Promise.all([brandApi.list(), deviceTypeApi.list()])
  brands.value = b.data || []
  deviceTypes.value = d.data || []
}

// ========================= 新建/编辑模板 =========================
const tplDialogVisible = ref(false)
const tplActiveTab = ref('meta')
const tplSaving = ref(false)
const llmAssisting = ref(false)

function emptyTemplate(): ModelTemplate {
  return { templateCode: '', brandCode: '', seriesCode: '', deviceTypeCode: '', templateSignature: '', templateStruct: '', requiredSlots: '', exampleInputs: '', status: 'draft', grayRatio: 1, support: 0, confidence: 1, remark: '' }
}
const editing = reactive<ModelTemplate>(emptyTemplate())
const testReq = reactive({ regex: '', sample: '', compactWhitespace: true })
const testResult = ref<RegexTestResponse | null>(null)
const testLoading = ref(false)

const structPlaceholder = `{
  "regex": "^iC65(?<breaking>[NHL])(?<curve>[BCDKZ])(?<current>\\\\d{1,3})(?<pole>[1-4])P$",
  "segments": [
    { "name": "series", "value": "iC65" },
    { "name": "breaking", "groupName": "breaking", "table": "iC65_BREAKING" },
    { "name": "current", "groupName": "current", "unit": "A" },
    { "name": "pole", "groupName": "pole", "table": "iC65_POLE" }
  ]
}`

function openCreateTemplate(row: GoldDataset | null) {
  Object.assign(editing, emptyTemplate())
  testResult.value = null
  testReq.regex = ''
  testReq.sample = ''
  if (row) {
    editing.brandCode = row.brandHint || ''
    editing.seriesCode = row.seriesLabel || ''
    if (row.modelCode) {
      editing.exampleInputs = JSON.stringify([row.modelCode])
      testReq.sample = row.modelCode
    }
    const brand = (row.brandHint || '').toLowerCase().replace(/[\s/\\]+/g, '_')
    const series = (row.seriesLabel || '').toLowerCase().replace(/[\s/\\]+/g, '_')
    if (brand && series) editing.templateCode = `${brand}_${series}_`
  }
  tplActiveTab.value = 'meta'
  tplDialogVisible.value = true
}

async function onLlmAssist() {
  llmAssisting.value = true
  try {
    ElMessage.info('LLM 辅助功能建设中，请手动填写结构定义，或参考「单条解析」页的 AI 推断结果。')
  } finally {
    llmAssisting.value = false
  }
}

async function onRegexTest() {
  if (!testReq.regex) { ElMessage.warning('请先填写正则表达式'); return }
  if (!testReq.sample) { ElMessage.warning('请先填写样例输入'); return }
  testLoading.value = true
  try {
    const r = await templateApi.regexTest(testReq)
    testResult.value = r.data ?? null
  } finally {
    testLoading.value = false
  }
}
function copyToStruct() {
  if (!testReq.regex) { ElMessage.warning('请先填写正则表达式'); return }
  try {
    const obj = JSON.parse(editing.templateStruct || '{}')
    obj.regex = testReq.regex
    editing.templateStruct = JSON.stringify(obj, null, 2)
  } catch {
    editing.templateStruct = JSON.stringify({ regex: testReq.regex, segments: [] }, null, 2)
  }
  tplActiveTab.value = 'struct'
  ElMessage.success('已写入结构定义的 regex 字段')
}

async function onSaveTemplate() {
  if (!editing.templateCode || !editing.brandCode || !editing.seriesCode || !editing.deviceTypeCode) {
    ElMessage.warning('模板编码 / 品牌 / 系列 / 设备类型 均为必填项'); return
  }
  if (!editing.templateStruct) { ElMessage.warning('请到「结构与正则」标签页填写结构定义'); return }
  tplSaving.value = true
  try {
    if (editing.id) { await templateApi.update(editing.id, editing) } else { await templateApi.create(editing) }
    ElMessage.success('保存成功')
    tplDialogVisible.value = false
    await Promise.all([reloadDraft(), loadTplStats()])
  } finally {
    tplSaving.value = false
  }
}

// ========================= 审核抽屉 =========================
const reviewVisible = ref(false)
const reviewLoading = ref(false)
const reviewActing = ref(false)
const reviewData = ref<TemplateSamplesResponse | null>(null)

const reviewSampleEmpty = computed(() => !reviewData.value?.samples || reviewData.value.samples.length === 0)
const reviewMissCount = computed(() => reviewData.value?.samples?.filter((s) => !s.matched).length ?? 0)
const reviewDiffSum = computed(() => reviewData.value?.samples?.reduce((acc, s) => acc + (s.diffCount ?? 0), 0) ?? 0)
const reviewRegex = computed(() => {
  const struct = reviewData.value?.template?.templateStruct
  if (!struct) return ''
  try { return JSON.parse(struct).regex || '' } catch { return '' }
})

function fieldEntries(row: { literals?: Record<string, string>; groups?: Record<string, string> }): Array<[string, string]> {
  const out: Array<[string, string]> = []
  if (row.literals) for (const [k, v] of Object.entries(row.literals)) out.push([k, v])
  if (row.groups) for (const [k, v] of Object.entries(row.groups)) out.push([k, v])
  return out
}

function openReview(row: ModelTemplate) {
  if (!row.id) return
  reviewVisible.value = true
  reviewData.value = null
  loadReview(row.id)
}
async function loadReview(id: number) {
  reviewLoading.value = true
  try {
    const r = await templateApi.samples(id)
    reviewData.value = r.data ?? null
  } catch (ex) {
    ElMessage.error('加载样本失败：' + ((ex as Error).message || ''))
  } finally {
    reviewLoading.value = false
  }
}
async function onReviewStatus(status: 'active' | 'archived') {
  if (!reviewData.value?.template?.id) return
  reviewActing.value = true
  try {
    await templateApi.changeStatus(reviewData.value.template.id, status)
    ElMessage.success(`状态已切换为：${tplStatusText(status)}`)
    reviewVisible.value = false
    await reloadAll()
  } finally {
    reviewActing.value = false
  }
}
function openEditFromReview() {
  if (!reviewData.value?.template) return
  Object.assign(editing, reviewData.value.template)
  try {
    const obj = JSON.parse(editing.templateStruct || '{}')
    if (obj.regex) testReq.regex = obj.regex
  } catch { /* */ }
  tplActiveTab.value = 'meta'
  tplDialogVisible.value = true
}

// ========================= Tab & 全局刷新 =========================
const activeMainTab = ref('gold')

function onTabChange(tab: string) {
  if (tab === 'draft') { reloadDraft(); loadTplStats() }
}

async function reloadAll() {
  await Promise.all([loadGoldStats(), reloadGold(), loadTplStats()])
  if (activeMainTab.value === 'draft') reloadDraft()
}

onMounted(async () => {
  await loadDicts()
  reloadAll()
  reloadDraft()
})
</script>

<style scoped lang="scss">
.workbench-page {
  padding: 16px 20px;
  display: flex;
  flex-direction: column;
  gap: 12px;
}
.top-bar {
  display: flex;
  align-items: center;
  gap: 16px;
  background: #fff;
  border-radius: 6px;
  padding: 12px 16px;
  box-shadow: 0 1px 4px rgba(0,0,0,.08);
  flex-wrap: wrap;
}
.progress-block {
  flex: 1;
  min-width: 260px;
  display: flex;
  flex-direction: column;
  gap: 6px;
}
.progress-label {
  display: flex;
  align-items: center;
  gap: 4px;
  font-size: 13px;
}
.progress-title { font-weight: 600; margin-right: 4px; }
.top-actions { display: flex; gap: 8px; flex-wrap: wrap; }
.main-body { flex: 1; }
.series-card {
  :deep(.el-card__body) { padding: 8px; }
}
.cov-text { font-size: 11px; color: #909399; margin-left: 4px; }
.flex-row { display: flex; align-items: center; gap: 6px; }
.flex-grow { flex: 1; }
.toolbar {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 12px;
}
.stats-inline { display: flex; align-items: center; gap: 6px; margin-left: auto; }
.pager { margin-top: 12px; display: flex; justify-content: flex-end; }
.text-success { color: #67c23a; }
.text-warning { color: #e6a23c; }
.text-danger  { color: #f56c6c; }
.text-muted   { color: #909399; font-size: 12px; }
.mono {
  font-family: ui-monospace, Menlo, Consolas, monospace;
  font-size: 12px;
}
.json-block {
  background: #f5f7fa;
  padding: 10px;
  border-radius: 4px;
  max-height: 400px;
  overflow: auto;
  font-size: 12px;
  font-family: ui-monospace, Menlo, Consolas, monospace;
  white-space: pre-wrap;
  word-break: break-all;
}
.upload-header-actions {
  display: flex;
  align-items: center;
  gap: 10px;
}
.upload-tip {
  font-size: 12px;
  line-height: 1.7;
  margin-top: 8px;
  code { background: #f0f2f5; padding: 1px 4px; border-radius: 2px; font-size: 11.5px; }
}
.upload-report {
  margin-top: 12px;
  padding: 10px;
  background: #f5f7fa;
  border-radius: 4px;
  &.has-failed { background: #fef0f0; }
}
.error-list {
  font-size: 12px;
  margin: 0;
  padding-left: 18px;
  max-height: 200px;
  overflow: auto;
  li { line-height: 1.7; }
}
.struct-toolbar { display: flex; align-items: center; gap: 8px; margin-bottom: 10px; }
.test-result { font-size: 12px; }
.review-body { padding: 12px; overflow-y: auto; }
.review-meta { margin-bottom: 12px; }
.review-summary { display: flex; align-items: center; gap: 8px; margin: 10px 0; }
.review-table { margin-top: 10px; }
.review-footer { display: flex; justify-content: flex-end; gap: 8px; }
.regex-block {
  font-family: ui-monospace, Menlo, Consolas, monospace;
  font-size: 11px;
  word-break: break-all;
  white-space: pre-wrap;
}
.kv-line {
  display: flex;
  gap: 6px;
  font-size: 12px;
  padding: 1px 0;
  &.diff { background: #fef0f0; border-radius: 2px; padding: 1px 4px; }
  .k { color: #909399; min-width: 80px; }
  .v { color: #303133; }
  .gold { color: #e6a23c; }
}
.normalized-line {
  font-size: 11px;
  color: #909399;
  font-family: ui-monospace, Menlo, Consolas, monospace;
}
</style>
