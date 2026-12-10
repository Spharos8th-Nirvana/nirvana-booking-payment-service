package com.nirvana.bookingpayment.booking.adapter.out.persistence;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.nirvana.bookingpayment.booking.application.port.out.LoadSaleReferencePort;
import com.nirvana.bookingpayment.booking.application.port.out.SaveSaleReferencePort;
import com.nirvana.bookingpayment.booking.domain.model.PolicyReference;
import com.nirvana.bookingpayment.booking.domain.model.ProgramReference;
import com.nirvana.bookingpayment.booking.domain.model.TempleGate;

import lombok.RequiredArgsConstructor;

// 사찰·가격·환불 규정 사본 조회와 이벤트 사본 저장 포트를 JPA로 구현한다.
@Component
@RequiredArgsConstructor
public class SaleReferencePersistenceAdapter implements LoadSaleReferencePort, SaveSaleReferencePort {

	private final TempleGateJpaRepository templeGateJpaRepository;
	private final ProgramReferenceJpaRepository programReferenceJpaRepository;
	private final PolicyReferenceJpaRepository policyReferenceJpaRepository;
	private final TempleGateMapper templeGateMapper;
	private final ProgramReferenceMapper programReferenceMapper;
	private final PolicyReferenceMapper policyReferenceMapper;

	@Override
	public Optional<TempleGate> findTempleGate(UUID templeUuid) {
		return templeGateJpaRepository.findById(templeUuid).map(templeGateMapper::toDomain);
	}

	@Override
	public Optional<ProgramReference> findProgramReference(UUID programUuid) {
		return programReferenceJpaRepository.findById(programUuid).map(programReferenceMapper::toDomain);
	}

	@Override
	public Optional<PolicyReference> findPolicyReference(UUID templeUuid) {
		return policyReferenceJpaRepository.findById(templeUuid).map(policyReferenceMapper::toDomain);
	}

	@Override
	public List<TempleGate> listTempleGates(Collection<UUID> templeUuids) {
		return templeGateJpaRepository.findAllById(templeUuids).stream()
			.map(templeGateMapper::toDomain)
			.toList();
	}

	@Override
	public void saveProgramReference(ProgramReference reference) {
		programReferenceJpaRepository.save(programReferenceMapper.toJpaEntity(reference));
	}

	@Override
	public void saveTempleGate(TempleGate gate) {
		templeGateJpaRepository.save(templeGateMapper.toJpaEntity(gate));
	}

	@Override
	public void savePolicyReference(PolicyReference reference) {
		policyReferenceJpaRepository.save(policyReferenceMapper.toJpaEntity(reference));
	}
}
