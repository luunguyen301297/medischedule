import 'package:flutter/foundation.dart';

@immutable
class UserModel {
  const UserModel({
    required this.id,
    required this.email,
    required this.fullName,
    required this.role,
    this.username,
    this.phone,
    this.enabled = true,
  });

  final int id;
  final String email;
  final String? username;
  final String fullName;
  final String? phone;
  final String role;
  final bool enabled;

  bool get isPatient => role == 'PATIENT';

  factory UserModel.fromJson(Map<String, dynamic> json) {
    return UserModel(
      id: (json['id'] as num?)?.toInt() ?? 0,
      email: (json['email'] ?? '').toString(),
      username: json['username']?.toString(),
      fullName: (json['fullName'] ?? '').toString(),
      phone: json['phone']?.toString(),
      role: (json['role'] ?? '').toString(),
      enabled: json['enabled'] as bool? ?? true,
    );
  }
}

@immutable
class TokenResponseModel {
  const TokenResponseModel({
    required this.accessToken,
    required this.mfaRequired,
    this.user,
  });

  final String? accessToken;
  final bool mfaRequired;
  final UserModel? user;

  factory TokenResponseModel.fromJson(Map<String, dynamic> json) {
    final rawUser = json['user'];
    return TokenResponseModel(
      accessToken: json['accessToken']?.toString(),
      mfaRequired: json['mfaRequired'] as bool? ?? false,
      user: rawUser is Map<String, dynamic>
          ? UserModel.fromJson(rawUser)
          : (rawUser is Map
              ? UserModel.fromJson(Map<String, dynamic>.from(rawUser))
              : null),
    );
  }
}
