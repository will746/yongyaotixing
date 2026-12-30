'use strict';

const cloud = require('wx-server-sdk');
const { SPACES_COLLECTION, handleInvocation } = require('./core');

cloud.init({ env: cloud.DYNAMIC_CURRENT_ENV });
// 只有确实不存在的文档才返回 null。数据库错误交给入口处理，避免误判未绑定。
const db = cloud.database({ throwOnNotFound: false });

async function findUniqueSpace(filter) {
  const { data } = await db.collection(SPACES_COLLECTION).where(filter).limit(2).get();
  if (data.length > 1) return { ambiguous: true };
  return data.length ? { ...data[0], familyCode: data[0]._id } : null;
}

async function findSpacesByOpenId(memberOpenIds) {
  if (!memberOpenIds) return [];
  const { data } = await db.collection(SPACES_COLLECTION).where({ memberOpenIds }).limit(20).get();
  return (Array.isArray(data) ? data : []).map(doc => ({ ...doc, familyCode: doc._id }));
}

function documents(client) {
  return {
    async getDocOrNull(collection, id) {
      const { data } = await client.collection(collection).doc(id).get();
      return data;
    },
    async putDoc(collection, id, data) {
      const payload = { ...data };
      delete payload._id;
      await client.collection(collection).doc(id).set({ data: payload });
    },
    findSpaceByOpenId: memberOpenIds => findUniqueSpace({ memberOpenIds }),
    findSpacesByOpenId,
    findSpaceByPairCode: pairCode => findUniqueSpace({ pairCode })
  };
}

const store = {
  ...documents(db),
  // 事务里按文档 ID 读写。绑定码查询仅定位候选记录，兑换时会在事务内复核。
  transaction: run => db.runTransaction(async tx => {
    // 先读完所需日期，再提交本次所有写入。冲突重试时重新计算更新。
    const docs = documents(tx);
    const writes = [];
    const result = await run({ ...docs, putDoc: (...args) => { writes.push(args); } });
    if (result.ok) {
      for (const args of writes) await docs.putDoc(...args);
    }
    return result;
  })
};

exports.main = async (event) => {
  try {
    const wxContext = cloud.getWXContext() || {};
    return await handleInvocation(event, {
      store,
      syncSecret: process.env.SYNC_SECRET || '',
      source: wxContext.SOURCE || process.env.TCB_SOURCE || '',
      openId: wxContext.OPENID || '',
    });
  } catch (err) {
    console.error('familySync failed', Number(err && err.errCode) || 'INTERNAL_ERROR');
    const isHttp = Boolean(event && typeof event.httpMethod === 'string');
    const errorPayload = {
      ok: false,
      error: 'INTERNAL_ERROR',
      message: '云端暂时不可用，请稍后重试',
    };
    if (isHttp) {
      return {
        isBase64Encoded: false,
        statusCode: 500,
        headers: { 'Content-Type': 'application/json; charset=utf-8' },
        body: JSON.stringify(errorPayload),
      };
    }
    return errorPayload;
  }
};
